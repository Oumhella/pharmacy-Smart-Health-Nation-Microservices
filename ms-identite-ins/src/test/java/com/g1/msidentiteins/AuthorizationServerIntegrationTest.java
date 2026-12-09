package com.g1.msidentiteins;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import com.g1.msidentiteins.support.TestDatabase;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end test of the authorization server infrastructure on a real MySQL 8:
 * Flyway migrations, JDBC persistence, client_credentials token issuance, JWKS/OIDC discovery,
 * and JWT validation on the smoke-test endpoint. Runs with the {@code dev} profile
 * (ephemeral signing key + seeded dev client). Eureka is disabled.
 * <p>
 * Database: a Testcontainers MySQL when Docker is available, otherwise an external database
 * given by {@code IT_DB_URL}, {@code IT_DB_USERNAME}, {@code IT_DB_PASSWORD}. If neither is
 * available the test is reported as SKIPPED (not silently passed).
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "eureka.client.enabled=false")
@ActiveProfiles("dev")
@EnabledIf(value = "com.g1.msidentiteins.support.TestDatabase#available", disabledReason = TestDatabase.DISABLED_REASON)
class AuthorizationServerIntegrationTest {

    private static final String ISSUER = "http://localhost:8001";
    private static final String CLIENT_ID = "platform-dev-client";
    private static final String CLIENT_SECRET = "dev-secret";
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("IDENTITY_ISSUER", () -> ISSUER);
        TestDatabase.register(registry);
    }

    @Test
    void flywayMigrationsAreApplied() {
        List<String> versions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank", String.class);
        assertThat(versions).contains("1", "2", "3");

        for (String table : List.of("oauth2_registered_client", "oauth2_authorization",
                "oauth2_authorization_consent", "SPRING_SESSION", "SPRING_SESSION_ATTRIBUTES")) {
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?",
                    Integer.class, table);
            assertThat(count).as(table).isEqualTo(1);
        }
    }

    @Test
    void devClientIsSeededWithEncodedSecret() {
        String secret = jdbcTemplate.queryForObject(
                "SELECT client_secret FROM oauth2_registered_client WHERE client_id = ?", String.class, CLIENT_ID);
        assertThat(secret).startsWith("{bcrypt}").doesNotContain(CLIENT_SECRET);
    }

    @Test
    void clientCredentialsTokenIsIssuedWithIssuerAndAudience() throws Exception {
        JsonNode token = requestToken();

        assertThat(token.path("token_type").asText()).isEqualTo("Bearer");
        assertThat(token.path("expires_in").asLong()).isBetween(890L, 900L);   // 15 min TTL

        String[] parts = token.path("access_token").asText().split("\\.");
        JsonNode header = mapper.readTree(Base64.getUrlDecoder().decode(parts[0]));
        JsonNode claims = mapper.readTree(Base64.getUrlDecoder().decode(parts[1]));
        assertThat(header.path("alg").asText()).isEqualTo("RS256");
        assertThat(header.path("kid").asText()).isNotBlank();
        assertThat(claims.path("iss").asText()).isEqualTo(ISSUER);
        assertThat(audiences(claims)).containsExactly("platform-api");
        assertThat(claims.path("sub").asText()).isEqualTo(CLIENT_ID);
        assertThat(claims.has("roles")).isFalse();

        // Persisted through JdbcOAuth2AuthorizationService, not in memory.
        Integer stored = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM oauth2_authorization a JOIN oauth2_registered_client c "
                        + "ON a.registered_client_id = c.id WHERE c.client_id = ? AND a.access_token_value IS NOT NULL",
                Integer.class, CLIENT_ID);
        assertThat(stored).isPositive();
    }

    @Test
    void wrongClientSecretIsRejected() throws Exception {
        HttpResponse<String> response = post("/oauth2/token", basic(CLIENT_ID, "wrong"), "grant_type=client_credentials");
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void jwksPublishesOnlyThePublicKeyWithKid() throws Exception {
        HttpResponse<String> response = get("/oauth2/jwks", null);
        assertThat(response.statusCode()).isEqualTo(200);

        JsonNode key = mapper.readTree(response.body()).path("keys").get(0);
        assertThat(key.path("kty").asText()).isEqualTo("RSA");
        assertThat(key.path("kid").asText()).isNotBlank();
        assertThat(key.has("d")).as("private exponent must not be published").isFalse();
    }

    @Test
    void openIdConfigurationAdvertisesConfiguredIssuer() throws Exception {
        HttpResponse<String> response = get("/.well-known/openid-configuration", null);
        assertThat(response.statusCode()).isEqualTo(200);

        JsonNode config = mapper.readTree(response.body());
        assertThat(config.path("issuer").asText()).isEqualTo(ISSUER);
        assertThat(config.path("jwks_uri").asText()).isEqualTo(ISSUER + "/oauth2/jwks");
        assertThat(config.path("token_endpoint").asText()).isEqualTo(ISSUER + "/oauth2/token");
    }

    @Test
    void pingRequiresValidToken() throws Exception {
        String accessToken = requestToken().path("access_token").asText();

        HttpResponse<String> ok = get("/api/v1/ins/ping", "Bearer " + accessToken);
        assertThat(ok.statusCode()).isEqualTo(200);
        JsonNode body = mapper.readTree(ok.body());
        assertThat(body.path("status").asText()).isEqualTo("ok");
        assertThat(body.path("subject").asText()).isEqualTo(CLIENT_ID);
        assertThat(audiences(body)).containsExactly("platform-api");

        assertThat(get("/api/v1/ins/ping", null).statusCode()).isEqualTo(401);
        assertThat(get("/api/v1/ins/ping", "Bearer not-a-jwt").statusCode()).isEqualTo(401);
    }

    @Test
    void unauthenticatedBrowserAuthorizationRequestRedirectsToLogin() throws Exception {
        String query = "response_type=code&client_id=" + CLIENT_ID + "&scope=openid"
                + "&redirect_uri=" + URLEncoder.encode("http://localhost:3000/callback", StandardCharsets.UTF_8)
                + "&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url("/oauth2/authorize?" + query)))
                .header("Accept", "text/html").GET().build();

        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(
                location -> assertThat(location).endsWith("/login"));
    }

    /**
     * No identifiable client on the client endpoints (public client without code_verifier, refresh
     * without client_id, revoke without client): OAuth2 401 invalid_client, never the login page, even
     * with "Accept: *&#47;*" (curl, browser fetch) which also matches text/html.
     */
    @Test
    void unauthenticatedClientRequestsGetInvalidClientNotLoginRedirect() throws Exception {
        String publicCodeExchange = "grant_type=authorization_code&client_id=" + CLIENT_ID + "&code=bogus"
                + "&redirect_uri=" + URLEncoder.encode("http://localhost:3000/callback", StandardCharsets.UTF_8);
        List<String[]> cases = List.of(
                new String[] {"/oauth2/token", publicCodeExchange},
                new String[] {"/oauth2/token", "grant_type=refresh_token&refresh_token=bogus"},
                new String[] {"/oauth2/revoke", "token=bogus"},
                new String[] {"/oauth2/introspect", "token=bogus"});
        for (String accept : List.of("*/*", "text/html", "application/json")) {
            for (String[] c : cases) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(url(c[0])))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .header("Accept", accept)
                        .POST(HttpRequest.BodyPublishers.ofString(c[1]))
                        .build();
                HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
                String what = "POST " + c[0] + " [" + c[1] + "] Accept: " + accept;
                assertThat(response.statusCode()).as(what).isEqualTo(401);
                assertThat(response.headers().firstValue("Location")).as(what).isEmpty();
                assertThat(mapper.readTree(response.body()).path("error").asText()).as(what).isEqualTo("invalid_client");
            }
        }
    }

    @Test
    void unauthenticatedAuthorizationRequestWithAnyAcceptStillRedirectsToLogin() throws Exception {
        String query = "response_type=code&client_id=" + CLIENT_ID + "&scope=openid"
                + "&redirect_uri=" + URLEncoder.encode("http://localhost:3000/callback", StandardCharsets.UTF_8)
                + "&code_challenge=E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM&code_challenge_method=S256";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url("/oauth2/authorize?" + query)))
                .header("Accept", "*/*").GET().build();

        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(response.headers().firstValue("Location")).hasValueSatisfying(
                location -> assertThat(location).endsWith("/login"));
    }

    @Test
    void healthIsPublic() throws Exception {
        assertThat(get("/actuator/health", null).statusCode()).isEqualTo(200);
        assertThat(get("/actuator/info", null).statusCode()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ helpers

    private JsonNode requestToken() throws Exception {
        HttpResponse<String> response = post("/oauth2/token", basic(CLIENT_ID, CLIENT_SECRET), "grant_type=client_credentials");
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return mapper.readTree(response.body());
    }

    private static List<String> audiences(JsonNode node) {
        JsonNode aud = node.path("aud").isMissingNode() ? node.path("audience") : node.path("aud");
        return aud.isArray()
                ? java.util.stream.StreamSupport.stream(aud.spliterator(), false).map(JsonNode::asText).toList()
                : List.of(aud.asText());
    }

    private static String basic(String user, String password) {
        return "Basic " + Base64.getEncoder().encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private HttpResponse<String> get(String path, String authorization) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url(path))).header("Accept", "application/json");
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        return http.send(builder.GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String authorization, String form) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url(path)))
                .header("Authorization", authorization)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(form))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
