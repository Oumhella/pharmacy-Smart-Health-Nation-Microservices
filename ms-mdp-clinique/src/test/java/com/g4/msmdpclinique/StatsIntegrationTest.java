package com.g4.msmdpclinique;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The counts against a real MongoDB, behind the real security chain. */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class StatsIntegrationTest extends AbstractMongoIntegrationTest {

    private static final String PATH = "/fhir/v1/mdp/stats";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ConsultationRepository consultations;
    @Autowired AuditEventRepository audits;

    @BeforeEach
    void reset() {
        consultations.deleteAll();
        audits.deleteAll();
    }

    @Test
    void returnsTheEnvelopeWithTheThreeCounts() throws Exception {
        // Distinct totals, so that no count can pass for another: 4 consultations, 3 documents, 2 refused writes.
        consultations.insert(consultation("cons-001", 2));
        consultations.insert(consultation("cons-002", 1));
        consultations.insert(consultation("cons-003", 0));
        consultations.insert(consultation("cons-004", null));
        audits.insert(audit("aud-001", "C", "4"));
        audits.insert(audit("aud-002", "U", "4"));
        audits.insert(audit("aud-003", "C", "0"));
        // A refused read (a file download, someone else's dossier) is not a refused écriture.
        audits.insert(audit("aud-004", "R", "4"));

        JsonNode body = fetch();

        assertThat(fieldNames(body)).containsExactly("source", "genere_le", "elements");
        assertThat(body.path("source").asText()).isEqualTo("dpi");
        assertThat(body.path("genere_le").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z");
        assertThat(body.path("elements")).isEqualTo(json.readTree("""
                [
                 {"code":"consultations_total","libelle":"Consultations enregistrées","donnees":{"valeur":4}},
                 {"code":"documents_crees_total","libelle":"Documents créés","donnees":{"valeur":3}},
                 {"code":"ecritures_refusees","libelle":"Écritures refusées","donnees":{"valeur":2}}
                ]
                """));
        assertThat(body.toString()).doesNotContain("pat-", "cons-", "aud-", "INPE", "uid:");
    }

    @Test
    void anEmptyDatabaseGivesZeros() throws Exception {
        assertThat(fetch().path("elements").findValues("valeur"))
                .extracting(JsonNode::asLong).containsExactly(0L, 0L, 0L);
    }

    @Test
    void thePublishedSampleHasTheShapeOfTheResponse() throws Exception {
        JsonNode sample = json.readTree(Files.readString(Path.of("doc/payloads/stats.json"), StandardCharsets.UTF_8));
        JsonNode body = fetch();

        assertThat(fieldNames(sample)).isEqualTo(fieldNames(body));
        assertThat(sample.path("source")).isEqualTo(body.path("source"));
        assertThat(sample.path("elements").findValuesAsText("code"))
                .isEqualTo(body.path("elements").findValuesAsText("code"));
        assertThat(sample.path("elements").findValuesAsText("libelle"))
                .isEqualTo(body.path("elements").findValuesAsText("libelle"));
    }

    @Test
    void userRolesAndOtherScopesAreForbidden() throws Exception {
        for (JwtRequestPostProcessor caller : List.of(
                authority("ROLE_MEDECIN"), authority("ROLE_SUPER_ADMIN"), authority("SCOPE_comptes.gestion"))) {
            mvc.perform(get(PATH).with(caller))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                    .andExpect(jsonPath("$.path").value(PATH));
        }
        assertThat(audits.count()).isZero();
    }

    @Test
    void headAndEncodedPathsDoNotBypassTheScope() throws Exception {
        mvc.perform(head(PATH).with(authority("ROLE_MEDECIN"))).andExpect(status().isForbidden());
        mvc.perform(get(URI.create("/fhir/v1/mdp/%73tats")).with(authority("ROLE_MEDECIN")))
                .andExpect(status().isForbidden());
    }

    @Test
    void noTokenIs401() throws Exception {
        mvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void theEndpointIsPublishedInTheOpenApiContract() throws Exception {
        String spec = mvc.perform(get("/docs/openapi.json"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        JsonNode operation = json.readTree(spec).path("paths").path(PATH).path("get");
        assertThat(fieldNames(operation.path("responses"))).contains("200", "401", "403");
        assertThat(operation.path("responses").path("200").path("content").path("application/json")
                .path("examples").has("stats")).isTrue();
    }

    private JsonNode fetch() throws Exception {
        String body = mvc.perform(get(PATH).with(authority("SCOPE_stats.read")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(body);
    }

    private static JwtRequestPostProcessor authority(String authority) {
        return jwt().authorities(new SimpleGrantedAuthority(authority));
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
            names.add(it.next());
        }
        return names;
    }

    /** {@code documents == null} leaves {@code attached_documents} absent from the stored document. */
    private static Consultation consultation(String id, Integer documents) {
        List<Consultation.AttachedDocument> attached = documents == null ? null : IntStream.range(0, documents)
                .mapToObj(i -> new Consultation.AttachedDocument("doc-" + id + "-" + i, "bilan", "pdf",
                        "key/" + id + "/" + i, Instant.now(), null, null))
                .toList();
        return new Consultation(id, "pat-001", "finished", "AMB", null, null, null, null, null,
                null, null, null, null, null, null, attached);
    }

    private static AuditEvent audit(String id, String action, String outcome) {
        return new AuditEvent(id, action, Instant.now(), outcome,
                new AuditEvent.Agent("human", "1", null, "MEDECIN", "127.0.0.1", null),
                new AuditEvent.EntityRef("Consultation", null, "pat-001"), "encounter.write", "permission_denied");
    }
}
