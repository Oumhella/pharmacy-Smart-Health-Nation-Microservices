package com.g4.macertsoc;

import com.g4.macertsoc.config.MacertProperties;
import com.g4.macertsoc.incident.DelaisQualification;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.securite.JetonsDeTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** T1 : le service démarre, expose ses sondes publiques et lit la configuration du §17.2. */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureObservability(tracing = false)
@ActiveProfiles("test")
@Import(JetonsDeTest.class)
class DemarrageTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    MacertProperties proprietes;

    @Autowired
    DelaisQualification delais;

    @Test
    void sondesPubliques() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        mvc.perform(get("/docs")).andExpect(status().is3xxRedirection());
    }

    @Test
    void routeHorsApiRefusee() throws Exception {
        mvc.perform(get("/console")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void configurationParDefaut() {
        assertThat(proprietes.delaiQualification()).isEqualTo(Duration.ofHours(4));
        assertThat(proprietes.delaiQualificationCritique()).isEqualTo(Duration.ofMinutes(30));
        assertThat(proprietes.regroupementFenetre()).isEqualTo(Duration.ofHours(2));
        assertThat(proprietes.m4().periodeMax()).isEqualTo(Duration.ofDays(31));
        assertThat(proprietes.m4().timeout()).isEqualTo(Duration.ofSeconds(3));
        assertThat(proprietes.sourcesAutorisees()).containsExactly("ms-identite-ins", "ms-ia-fraude", "ms-mdp-clinique"); // G1 et G4 (V5)
        assertThat(proprietes.client().toString()).contains("secret=***"); // jamais de secret dans les journaux
    }

    @Test
    void echeanceDeQualification() {
        Instant t = Instant.parse("2026-12-03T03:00:00Z");
        assertThat(delais.echeance(Gravite.GRAVE, t)).isEqualTo(Instant.parse("2026-12-03T07:00:00Z"));
        assertThat(delais.echeance(Gravite.CRITIQUE, t)).isEqualTo(Instant.parse("2026-12-03T03:30:00Z"));
    }
}
