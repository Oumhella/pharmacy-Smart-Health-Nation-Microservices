package com.g4.macertsoc.metier;

import com.fasterxml.jackson.databind.JsonNode;
import com.g4.macertsoc.admin.AnnuaireReferentsBase;
import com.g4.macertsoc.securite.ServiceReferent;
import com.g4.macertsoc.stats.ServiceStats;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** Administration (T28), référentiels (§10.6), indicateurs et rapport PDF (T27), supervision {@code /stats} (T41). */
class AdministrationEtIndicateursTest extends BaseTestMetier {

    @Autowired
    AnnuaireReferentsBase annuaire;
    @Autowired
    ServiceStats stats;

    /* ------------------------------------------------------------------ T28 · référents */

    @Test
    void referentsVerifiesChezG1() throws Exception {
        Reponse ajout = poster("/admin/referents", "admin", Map.of("uid", "3120", "groupe", "G2",
                "service", "ms-pharmacy-sentinel"));
        assertThat(ajout.statut()).isEqualTo(201);
        assertThat(ajout.texte("cree_par")).isEqualTo("1001");
        assertThat(annuaire.servicesDe("3120")).contains(new ServiceReferent("G2", "ms-pharmacy-sentinel"));

        assertThat(poster("/admin/referents", "admin", Map.of("uid", "3120", "groupe", "G2",
                "service", "ms-pharmacy-sentinel")).code()).as("doublon").isEqualTo("VALIDATION_ERROR");
        assertThat(poster("/admin/referents", "admin", Map.of("uid", "2218", "groupe", "G4",
                "service", "ms-macert-soc")).code()).as("compte inactif").isEqualTo("VALIDATION_ERROR");
        assertThat(poster("/admin/referents", "admin", Map.of("uid", "88888", "groupe", "G1",
                "service", "ms-identite-ins")).code()).as("compte inconnu").isEqualTo("VALIDATION_ERROR");
        assertThat(poster("/admin/referents", "admin", Map.of("uid", "3120", "groupe", "G2",
                "service", "Pharmacie Sentinelle")).statut()).isEqualTo(400);
        assertThat(poster("/admin/referents", "admin", Map.of("uid", "3120", "groupe", "G9",
                "service", "ms-x")).statut()).isEqualTo(400);

        assertThat(lire("/admin/referents", "admin").corps().findValuesAsText("uid")).contains("3120");
        assertThat(supprimer("/admin/referents/3120", "admin").statut()).isEqualTo(204);
        assertThat(annuaire.servicesDe("3120")).isEmpty();
        assertThat(supprimer("/admin/referents/3120", "admin").statut()).isEqualTo(404);
    }

    /* ------------------------------------------------------------------ T28 · sources */

    @Test
    void sourcesAdministrees() throws Exception {
        JsonNode sources = lire("/admin/sources", "admin").corps();
        assertThat(sources.findValuesAsText("service")).contains("ms-identite-ins", "ms-ia-fraude", "ms-mdp-clinique");

        Reponse creee = remplacer("/admin/sources/ms-test-nouvelle", "admin",
                Map.of("active", true, "groupe", "G5", "types_autorises", List.of("ECHANGE_REFUSE")));
        assertThat(creee.statut()).isEqualTo(200);
        assertThat(creee.corps().get("types_autorises").get(0).asText()).isEqualTo("ECHANGE_REFUSE");
        Reponse modifiee = remplacer("/admin/sources/ms-test-nouvelle", "admin",
                Map.of("active", false, "types_autorises", List.of("ECHANGE_REFUSE", "PARTENAIRE_INCONNU")));
        assertThat(modifiee.corps().get("active").asBoolean()).isFalse();
        assertThat(modifiee.corps().get("types_autorises")).hasSize(2);
        assertThat(remplacer("/admin/sources/ms-inexistant", "admin", Map.of("active", true)).statut()).isEqualTo(404);
        assertThat(remplacer("/admin/sources/ms-test-nouvelle", "admin", Map.of("active", true, "groupe", "G1")).statut())
                .isEqualTo(400);
        assertThat(remplacer("/admin/sources/ms-test-nouvelle", "admin", Map.of("active", true, "types_autorises",
                List.of("TYPE_INVENTE"))).statut()).isEqualTo(400);
    }

    /* ------------------------------------------------------------------ §10.6 · référentiels */

    @Test
    void referentielsLisiblesParToutJeton() throws Exception {
        JsonNode r = lire("/referentiels", "source").corps();
        assertThat(r.get("gravites")).hasSize(4);
        assertThat(r.get("types_incident")).hasSize(9);
        assertThat(r.get("decisions_s2")).hasSize(4);
        assertThat(r.get("sources").get("ms-ia-fraude").toString()).contains("COMPTE_COMPROMIS", "USURPATION");
        assertThat(r.get("type_evenement_vers_incident").get("ABUS_PORTAIL").asText()).isEqualTo("INDISPONIBILITE");
        assertThat(r.get("natures_cible")).hasSize(9);
        assertThat(lire("/referentiels", "patient").statut()).isEqualTo(200);
    }

    /* ------------------------------------------------------------------ T27 · indicateurs et rapport */

    @Test
    void indicateursNationauxOuParEtablissement() throws Exception {
        String numero = declarer("RANCONGICIEL", "CRITIQUE", null);
        qualifier(numero, "RANCONGICIEL", "CRITIQUE", null);

        JsonNode national = lire("/indicateurs", "analyste").corps();
        assertThat(national.get("perimetre").asText()).isEqualTo("NATIONAL");
        assertThat(national.get("incidents").asLong()).isPositive();
        assertThat(national.get("par_gravite")).hasSize(4);
        assertThat(national.get("par_type")).hasSize(9);
        assertThat(national.get("par_etablissement").has("CHU_TETOUAN")).isTrue();
        assertThat(national.get("qualification").get("qualifies").asLong()).isPositive();
        assertThat(national.get("qualification").get("taux_dans_delai_pct").asDouble()).isBetween(0.0, 100.0);

        JsonNode rssi = lire("/indicateurs", "rssi").corps();
        assertThat(rssi.get("perimetre").asText()).isEqualTo("CHU_TETOUAN");
        assertThat(rssi.get("par_etablissement").isNull()).isTrue();
        JsonNode fes = lire("/indicateurs", "rssi-fes").corps();
        assertThat(fes.get("incidents").asLong()).isLessThan(national.get("incidents").asLong());
        assertThat(lire("/indicateurs", "admin").statut()).isEqualTo(200);

        String du = horloge.instant().toString();
        String au = horloge.instant().minus(Duration.ofDays(1)).toString();
        assertThat(lire("/indicateurs?du=" + du + "&au=" + au, "analyste").statut()).isEqualTo(400);
        assertThat(lire("/indicateurs?du=" + horloge.instant().minus(Duration.ofDays(400)) + "&au=" + du, "analyste")
                .statut()).isEqualTo(400);
    }

    @Test
    void rapportReglementairePdf() throws Exception {
        declarer("FUITE_DONNEES", "GRAVE", null);
        Reponse pdf = lire("/indicateurs/rapport.pdf", "admin");
        assertThat(pdf.statut()).isEqualTo(200);
        assertThat(pdf.resultat.getResponse().getContentType()).isEqualTo("application/pdf");
        assertThat(new String(pdf.octets(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(pdf.octets().length).isGreaterThan(1500);
        assertThat(pdf.resultat.getResponse().getHeader("Content-Disposition")).contains("rapport-macert-");
        assertThat(lire("/indicateurs/rapport.pdf", "rssi").statut()).isEqualTo(403);
    }

    /* ------------------------------------------------------------------ T41 · /stats */

    @Test
    void statistiquesDeSupervision() throws Exception {
        declarer("HAMECONNAGE", "MOYEN", null);
        stats.invalider();
        Reponse r = lire("/stats", "hub");
        assertThat(r.statut()).isEqualTo(200);
        JsonNode corps = r.corps();
        assertThat(corps.get("source").asText()).isEqualTo("macert");
        assertThat(corps.get("genere_le").asText()).isNotBlank();
        Set<String> codes = new HashSet<>(corps.get("elements").findValuesAsText("code"));
        assertThat(codes).contains("incidents_ouverts", "incidents_ouverts_par_statut", "incidents_declares_30j_par_gravite",
                "incidents_declares_30j_par_type", "incidents_declares_par_mois", "qualifications_en_retard",
                "fausses_alertes_30j_pct", "evenements_recus_24h_par_source", "recommandations_par_statut",
                "recertifications_ia_demandees_30j");
        assertThat(codes).hasSize(corps.get("elements").size());
        corps.get("elements").forEach(e -> assertThat(e.get("donnees").isObject()).isTrue());
        String texte = corps.toString();
        assertThat(texte).doesNotContain("INC-").doesNotContain("CHU_TETOUAN").doesNotContain("1187");
        JsonNode parMois = corps.get("elements").findParents("code").stream()
                .filter(e -> e.get("code").asText().equals("incidents_declares_par_mois")).findFirst().orElseThrow();
        assertThat(parMois.get("donnees").get("points")).hasSize(6);

        // Cache de 5 min : une nouvelle déclaration n'apparaît qu'après expiration
        String avant = lire("/stats", "hub").texte("genere_le");
        declarer("HAMECONNAGE", "MOYEN", null);
        assertThat(lire("/stats", "hub").texte("genere_le")).isEqualTo(avant);
        horloge.avancer(Duration.ofMinutes(6));
        assertThat(lire("/stats", "hub").texte("genere_le")).isNotEqualTo(avant);
    }
}
