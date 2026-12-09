package com.g4.mscertificationdmia.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.g4.mscertificationdmia.storage.StorageService;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * End-to-end tests of the real application without Docker:
 * <ul>
 *   <li>a real PostgreSQL 16 (embedded binaries) migrated by Flyway (V1 + V10, triggers included);</li>
 *   <li>WireMock standing in for ms-identite-ins (JWKS + token endpoint), S1, S3 and the researcher's AI;</li>
 *   <li>real RS256 tokens signed by a test key and validated by the real security chain (iss, aud, exp);</li>
 *   <li>an in-memory object store instead of MinIO.</li>
 * </ul>
 * The database is shared by every test (one Spring context): each test uses its own aiIds.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(IntegrationTestBase.StorageOverride.class)
public abstract class IntegrationTestBase {

    protected static final String ISSUER = "http://identite.test";
    protected static final String AUDIENCE = "platform-api";
    protected static final String ENCRYPTION_KEY = Base64.getEncoder().encodeToString(new byte[32]);

    protected static final EmbeddedPostgres POSTGRES;
    protected static final WireMockServer WIREMOCK;
    private static final RSAKey SIGNING_KEY;

    static {
        try {
            POSTGRES = EmbeddedPostgres.builder().start();
            SIGNING_KEY = new RSAKeyGenerator(2048).keyID("it-key").generate();
        } catch (Exception e) {
            throw new IllegalStateException("Cannot start the test infrastructure", e);
        }
        WIREMOCK = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        WIREMOCK.start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            WIREMOCK.stop();
            try {
                POSTGRES.close();
            } catch (IOException ignored) {
                // JVM is exiting
            }
        }));
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
        r.add("spring.security.oauth2.resourceserver.jwt.jwk-set-uri", () -> WIREMOCK.baseUrl() + "/oauth2/jwks");
        r.add("spring.security.oauth2.client.provider.identite.token-uri", () -> WIREMOCK.baseUrl() + "/oauth2/token");
        r.add("spring.security.oauth2.client.registration.s2-service.client-secret", () -> "s2-secret");
        r.add("s2.security.issuer", () -> ISSUER);
        r.add("s2.security.audience", () -> AUDIENCE);
        r.add("s2.security.encryption-key", () -> ENCRYPTION_KEY);
        r.add("s2.s1.base-url", WIREMOCK::baseUrl);
        r.add("s2.s3.base-url", WIREMOCK::baseUrl);
        r.add("s2.storage.endpoint", () -> "http://localhost:9");
        r.add("s2.storage.access-key", () -> "x");
        r.add("s2.storage.secret-key", () -> "y");
        r.add("s2.scheduling.enabled", () -> "false");
        r.add("s2.evaluation.prediction.allowed-hosts", () -> "localhost");
        r.add("eureka.client.enabled", () -> "false");
    }

    @TestConfiguration
    static class StorageOverride {
        @Bean
        @Primary
        StorageService inMemoryStorage() {
            return new InMemoryStorageService();
        }
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected JdbcTemplate jdbc;

    protected static final String RESEARCHER = "u-res-1";
    protected static final String OTHER_RESEARCHER = "u-res-2";

    @org.junit.jupiter.api.BeforeEach
    void baseStubs() {
        WIREMOCK.stubFor(WireMock.get(urlPathEqualTo("/oauth2/jwks"))
                .willReturn(okJson(new JWKSet(SIGNING_KEY.toPublicJWK()).toString())));
        WIREMOCK.stubFor(WireMock.post(urlPathEqualTo("/oauth2/token"))
                .willReturn(okJson("{\"access_token\":\"s2-service-token\",\"token_type\":\"Bearer\",\"expires_in\":3600}")));
    }

    // ---------------------------------------------------------------- tokens

    protected static String userToken(String uid, String... roles) {
        return sign(base(uid).claim("uid", uid).claim("roles", List.of(roles)).build());
    }

    protected static String serviceToken(String sub, String... scopes) {
        JWTClaimsSet.Builder b = base(sub);
        if (scopes.length > 0) b.claim("scope", List.of(scopes));
        return sign(b.build());
    }

    protected static String researcher() { return userToken(RESEARCHER, "CHERCHEUR"); }
    protected static String otherResearcher() { return userToken(OTHER_RESEARCHER, "CHERCHEUR"); }
    protected static String agent() { return userToken("agent-1", "AGENT_AGENCE"); }
    protected static String committee() { return userToken("comite-1", "MEMBRE_COMITE_CERT"); }
    protected static String s3Service() { return serviceToken("ms-macert-soc"); }

    private static JWTClaimsSet.Builder base(String subject) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder().subject(subject).issuer(ISSUER).audience(AUDIENCE)
                .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(600)));
    }

    private static String sign(JWTClaimsSet claims) {
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(SIGNING_KEY.getKeyID()).build(),
                    claims);
            jwt.sign(new RSASSASigner(SIGNING_KEY));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    protected static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    // ---------------------------------------------------------------- S1 stub

    protected static String newAiId() {
        return "ai-" + UUID.randomUUID().toString().substring(0, 12);
    }

    protected static void stubS1(String aiId, String riskClass, String status, String ownerUid) {
        WIREMOCK.stubFor(WireMock.get(urlPathEqualTo("/api/v1/ai-grc/ai-systems/" + aiId)).willReturn(okJson("""
                {"aiId":"%s","name":"Model %s","version":"1.0.0","organization":"Lab Test","publicSector":true,
                 "riskClass":"%s","status":"%s","certificationRequired":%s,"ownerUid":"%s"}
                """.formatted(aiId, aiId, riskClass, status, "HIGH".equals(riskClass), ownerUid))));
    }

    // ---------------------------------------------------------------- flow helpers (Person 1 endpoints)

    protected JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    protected JsonNode perform(MockHttpServletRequestBuilder request, int expectedStatus) throws Exception {
        MvcResult result = mvc.perform(request).andReturn();
        assertThat(result.getResponse().getStatus())
                .as(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(expectedStatus);
        String content = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        return content.isBlank() ? json.nullNode() : json.readTree(content);
    }

    protected static MockHttpServletRequestBuilder jsonPost(String url, String token, Object body) throws Exception {
        return auth(post(url), token).contentType(MediaType.APPLICATION_JSON)
                .content(new ObjectMapper().findAndRegisterModules().writeValueAsString(body));
    }

    /** Opens a dossier and drives it to IN_EVALUATION through the real API. Returns the dossier id. */
    protected String dossierInEvaluation(String aiId, String riskClass) throws Exception {
        stubS1(aiId, riskClass, "REGISTERED", RESEARCHER);
        String id = perform(jsonPost("/api/v1/certification/dossiers", researcher(), Map.of("aiId", aiId)), 201)
                .get("id").asText();
        upload(id, "TECHNICAL_DOC", "tech.pdf", "%PDF-1.4 technical documentation".getBytes());
        upload(id, "INTERNAL_TEST_RESULTS", "results.json", "{\"accuracy\":0.9}".getBytes());
        if ("HIGH".equals(riskClass)) upload(id, "SECURITY_AUDIT", "audit.pdf", "%PDF-1.4 audit".getBytes());
        perform(auth(post("/api/v1/certification/dossiers/" + id + "/submit"), researcher()), 200);
        perform(auth(post("/api/v1/certification/dossiers/" + id + "/claim"), agent()), 200);
        perform(auth(post("/api/v1/certification/dossiers/" + id + "/accept"), agent()), 200);
        return id;
    }

    protected void upload(String dossierId, String docType, String name, byte[] content) throws Exception {
        perform(auth(multipart("/api/v1/certification/dossiers/" + dossierId + "/documents")
                .file(new MockMultipartFile("file", name, MediaType.APPLICATION_OCTET_STREAM_VALUE, content))
                .param("docType", docType), researcher()), 201);
    }

    protected String testSet(String csv, String... subgroups) throws Exception {
        var request = multipart("/api/v1/certification/test-sets")
                .file(new MockMultipartFile("file", "set.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))
                .param("name", "TS-" + UUID.randomUUID().toString().substring(0, 8))
                .param("taskType", "binary-classification")
                .param("recordCount", String.valueOf(csv.lines().count() - 1));
        if (subgroups.length > 0) request.param("subgroupAttributes", subgroups);
        return perform(auth(request, agent()), 201).get("id").asText();
    }

    protected static final String SMALL_TEST_SET = """
            id,age,sex,label
            r1,54,F,positive
            r2,63,M,negative
            r3,41,F,positive
            r4,70,M,negative
            r5,35,F,negative
            r6,58,M,positive
            """;

    /** Manual evaluation entered and finalized: the dossier becomes EVALUATED. Returns the evaluation id. */
    protected String evaluateManually(String dossierId, double sensitivity, double specificity) throws Exception {
        String testSetId = testSet(SMALL_TEST_SET, "sex");
        String evaluationId = perform(jsonPost("/api/v1/certification/dossiers/" + dossierId + "/evaluations", agent(),
                Map.of("mode", "MANUAL", "testSetId", testSetId)), 201).get("id").asText();
        perform(auth(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/v1/certification/evaluations/" + evaluationId + "/results"), agent())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"metrics":{"accuracy":0.91,"sensitivity":%s,"specificity":%s,"f1":0.89},
                         "bias":{"attribute":"sex","groups":{"F":{"sensitivity":0.87},"M":{"sensitivity":0.89}},"maxGap":0.02},
                         "robustness":{"perturbation":"gaussian_noise","accuracy":0.86,"drop":0.05},
                         "notes":"Run on the sealed set."}
                        """.formatted(sensitivity, specificity)), 200);
        perform(auth(post("/api/v1/certification/evaluations/" + evaluationId + "/finalize"), agent()), 200);
        return evaluationId;
    }

    /** A certified AI in the public registry. Returns the certificate number. */
    protected String certifiedAi(String aiId) throws Exception {
        String dossierId = dossierInEvaluation(aiId, "HIGH");
        evaluateManually(dossierId, 0.95, 0.93);
        return perform(jsonPost("/api/v1/certification/dossiers/" + dossierId + "/decision", committee(),
                Map.of("outcome", "CERTIFIED", "justification", "Meets HIGH thresholds.")), 201)
                .get("certificateNumber").asText();
    }

    protected static void resetS3Requests() {
        WIREMOCK.resetRequests();
    }

    protected static WireMock wiremock() {
        return new WireMock(WIREMOCK.port());
    }

    protected static com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder status(int status) {
        return aResponse().withStatus(status);
    }
}
