package com.g4.macertsoc.metier;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Supervision M2 de l'administration (T30) : liste des incidents soumis à M2 uniquement, détail interdit. */
class SupervisionM2AdminTest extends BaseTestMetier {

    @Test
    void administrationVoitSeulementLesIncidentsSoumisAM2() throws Exception {
        String avecM2 = declarer("INCIDENT_IA", "GRAVE", "IA-RADIO-01");
        qualifier(avecM2, "INCIDENT_IA", "GRAVE", "IA-RADIO-01");
        String sansM2 = declarer("HAMECONNAGE", "FAIBLE", null);

        JsonNode liste = lire("/incidents?m2=true&size=100", "admin").corps();
        assertThat(liste.get("content").findValuesAsText("numero")).contains(avecM2).doesNotContain(sansM2);
        assertThat(liste.get("content").findValuesAsText("notification_m2")).doesNotContain("NON_APPLICABLE");

        assertThat(lire("/incidents", "admin").statut()).isEqualTo(403);
        assertThat(lire("/incidents?m2=false", "admin").statut()).isEqualTo(403);
        assertThat(lire("/incidents/" + avecM2, "admin").statut()).isEqualTo(403);
        assertThat(lire("/incidents/" + avecM2 + "/notifications-m2", "admin").statut()).isEqualTo(200);

        JsonNode analyste = lire("/incidents?m2=false&size=100", "analyste").corps();
        assertThat(analyste.get("content").findValuesAsText("numero")).contains(sansM2).doesNotContain(avecM2);
    }
}
