package com.g4.macertsoc.metier;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code GET /moi} : profil lu dans le jeton, dont le front déduit les espaces (T29). */
class ProfilMoiTest extends BaseTestMetier {

    @Test
    void profilDuReferentEtDuRssi() throws Exception {
        JsonNode referent = lire("/moi", "referent").corps();
        assertThat(referent.get("uid").asText()).isEqualTo("2047");
        assertThat(referent.at("/services_referent/0/service").asText()).isEqualTo("ms-identite-ins");

        JsonNode rssi = lire("/moi", "rssi").corps();
        assertThat(rssi.get("roles").toString()).contains("DECLARANT_HOPITAL");
        assertThat(rssi.get("etablissement_actif").asText()).isEqualTo("CHU_TETOUAN");
        assertThat(rssi.get("services_referent")).isEmpty();
    }

    @Test
    void jetonObligatoire() throws Exception {
        int statut = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get(API + "/moi")).andReturn().getResponse().getStatus();
        assertThat(statut).isEqualTo(401);
    }
}
