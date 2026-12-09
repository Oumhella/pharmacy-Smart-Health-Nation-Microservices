package com.g4.mscertificationdmia.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** Task 2.6: agency indicators and the supervision envelope collected by the Health Data Hub (G3). */
class IndicatorsAndStatsIT extends IntegrationTestBase {

    private static final String API = "/api/v1/certification";

    private static JsonNode element(JsonNode stats, String code) {
        for (JsonNode e : stats.get("elements")) if (e.get("code").asText().equals(code)) return e;
        return null;
    }

    @Test
    void statsFollowTheHubEnvelopeAndRequireTheServiceScope() throws Exception {
        perform(get(API + "/stats"), 401);
        perform(auth(get(API + "/stats"), agent()), 403);                                 // a user role is not enough
        perform(auth(get(API + "/stats"), serviceToken("ms-entrepot-omop")), 403);       // service without scope

        JsonNode before = perform(auth(get(API + "/stats"), serviceToken("ms-entrepot-omop", "stats.read")), 200);
        long certifiedBefore = element(before, "ia_certifiees_total").get("donnees").get("valeur").asLong();

        certifiedAi(newAiId());

        JsonNode stats = perform(auth(get(API + "/stats"), serviceToken("ms-entrepot-omop", "stats.read")), 200);
        assertThat(stats.get("source").asText()).isEqualTo("certification");
        assertThat(stats.get("genere_le").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z");
        List<String> codes = new ArrayList<>();
        stats.get("elements").forEach(e -> codes.add(e.get("code").asText()));
        assertThat(codes).containsExactly("ia_certifiees_total", "ia_suspendues_total", "delai_moyen_instruction_jours",
                "dossiers_par_statut", "cas_suspension_ouverts");

        JsonNode certified = element(stats, "ia_certifiees_total");
        assertThat(certified.get("affichage").asText()).isEqualTo("kpi");
        assertThat(certified.get("donnees").get("valeur").asLong()).isEqualTo(certifiedBefore + 1);
        assertThat(certified.get("donnees").get("unite").asText()).isEqualTo("nombre");
        assertThat(element(stats, "delai_moyen_instruction_jours").get("donnees").get("unite").asText()).isEqualTo("jours");

        JsonNode bars = element(stats, "dossiers_par_statut").get("donnees");
        assertThat(bars.get("categories").toString()).isEqualTo(
                "[\"DRAFT\",\"SUBMITTED\",\"UNDER_REVIEW\",\"COMPLEMENT_REQUESTED\",\"IN_EVALUATION\",\"EVALUATED\",\"CERTIFIED\",\"REJECTED\"]");
        assertThat(bars.get("valeurs")).hasSize(8);

        // aggregates only: no uid, no dossier id
        assertThat(stats.toString()).doesNotContain(RESEARCHER).doesNotContain("comite-1");
    }

    @Test
    void indicatorsAreForAgencyStaffOnly() throws Exception {
        certifiedAi(newAiId());
        perform(auth(get(API + "/indicators"), researcher()), 403);
        JsonNode indicators = perform(auth(get(API + "/indicators"), committee()), 200);
        assertThat(indicators.get("certifiedCount").asLong()).isPositive();
        assertThat(indicators.get("averageProcessingDays").isNumber()).isTrue();
        assertThat(indicators.get("dossiersByStatus").get("CERTIFIED").asLong()).isPositive();
        assertThat(indicators.has("suspensionCases")).isTrue();
        assertThat(indicators.has("s3Deliveries")).isTrue();
        perform(auth(get(API + "/indicators"), agent()), 200);
    }
}
