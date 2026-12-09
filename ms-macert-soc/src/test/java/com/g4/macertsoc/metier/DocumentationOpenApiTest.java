package com.g4.macertsoc.metier;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** T33 · {@code /docs} (OpenAPI) décrit toutes les routes du contrat, sans jeton. */
class DocumentationOpenApiTest extends BaseTestMetier {

    private static final Map<String, List<String>> ROUTES = Map.ofEntries(
            Map.entry("/api/v1/macert/incidents", List.of("get", "post")),
            Map.entry("/api/v1/macert/incidents/{numero}", List.of("get")),
            Map.entry("/api/v1/macert/incidents/{numero}/assignation", List.of("post")),
            Map.entry("/api/v1/macert/incidents/{numero}/qualification", List.of("post")),
            Map.entry("/api/v1/macert/incidents/{numero}/fausse-alerte", List.of("post")),
            Map.entry("/api/v1/macert/incidents/{numero}/cloture", List.of("post")),
            Map.entry("/api/v1/macert/incidents/{numero}/messages", List.of("get", "post")),
            Map.entry("/api/v1/macert/incidents/{numero}/pieces-jointes", List.of("get", "post")),
            Map.entry("/api/v1/macert/pieces-jointes/{id}", List.of("get")),
            Map.entry("/api/v1/macert/incidents/{numero}/audits", List.of("get", "post")),
            Map.entry("/api/v1/macert/incidents/{numero}/notifications-m2", List.of("get")),
            Map.entry("/api/v1/macert/incidents/{numero}/notifications-m2/renvoi", List.of("post")),
            Map.entry("/api/v1/macert/incidents/{numero}/decisions-s2", List.of("post")),
            Map.entry("/api/v1/macert/incidents/{numero}/recommandations", List.of("post")),
            Map.entry("/api/v1/macert/incidents/{numero}/evenements/{evenementId}", List.of("post", "delete")),
            Map.entry("/api/v1/macert/evenements", List.of("get", "post")),
            Map.entry("/api/v1/macert/evenements/{id}", List.of("get")),
            Map.entry("/api/v1/macert/recommandations", List.of("get")),
            Map.entry("/api/v1/macert/recommandations/{id}", List.of("get", "patch")),
            Map.entry("/api/v1/macert/recommandations/{id}/confirmation", List.of("post")),
            Map.entry("/api/v1/macert/indicateurs", List.of("get")),
            Map.entry("/api/v1/macert/indicateurs/rapport.pdf", List.of("get")),
            Map.entry("/api/v1/macert/stats", List.of("get")),
            Map.entry("/api/v1/macert/referentiels", List.of("get")),
            Map.entry("/api/v1/macert/analystes", List.of("get")),
            Map.entry("/api/v1/macert/moi", List.of("get")),
            Map.entry("/api/v1/macert/admin/referents", List.of("get", "post")),
            Map.entry("/api/v1/macert/admin/referents/{uid}", List.of("delete")),
            Map.entry("/api/v1/macert/admin/sources", List.of("get")),
            Map.entry("/api/v1/macert/admin/sources/{service}", List.of("put")));

    @Test
    void toutesLesRoutesSontDocumentees() throws Exception {
        var r = mvc.perform(get("/v3/api-docs")).andReturn().getResponse();
        assertThat(r.getStatus()).as("documentation publique").isEqualTo(200);
        JsonNode doc = json.readTree(r.getContentAsString(StandardCharsets.UTF_8));
        JsonNode chemins = doc.get("paths");

        ROUTES.forEach((chemin, methodes) -> {
            assertThat(chemins.has(chemin)).as(chemin).isTrue();
            methodes.forEach(m -> assertThat(chemins.get(chemin).has(m)).as(m + " " + chemin).isTrue());
        });
        assertThat(doc.at("/components/securitySchemes/jeton-g1/scheme").asText()).isEqualTo("bearer");
        JsonNode post = chemins.get("/api/v1/macert/incidents").get("post");
        assertThat(post.get("parameters").findValuesAsText("name")).contains("Idempotency-Key", "X-Correlation-ID");
        assertThat(chemins.get("/api/v1/macert/incidents").get("get").get("parameters").findValuesAsText("name"))
                .doesNotContain("Idempotency-Key");
    }

    @Test
    void interfaceDocsAccessibleSansJeton() throws Exception {
        int statut = mvc.perform(get("/docs")).andReturn().getResponse().getStatus();
        assertThat(statut).isIn(200, 302);
    }
}
