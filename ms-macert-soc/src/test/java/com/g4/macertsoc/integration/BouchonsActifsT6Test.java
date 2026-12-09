package com.g4.macertsoc.integration;

import com.g4.macertsoc.incident.ClasseRisqueIa;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.integration.ClientCertificationS2.DemandeM2;
import com.g4.macertsoc.integration.bouchons.BouchonAuditS4;
import com.g4.macertsoc.integration.bouchons.BouchonCertificationS2;
import com.g4.macertsoc.integration.bouchons.BouchonRegistreIaS1;
import com.g4.macertsoc.securite.JetonsDeTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** T6 : lorsque {@code macert.stubs-enabled=true}, les bouchons S1, S2 et S4 sont activés. */
@SpringBootTest(properties = "macert.stubs-enabled=true")
@ActiveProfiles("test")
@Import(JetonsDeTest.class)
class BouchonsActifsT6Test {

    @Autowired
    ClientRegistreIaS1 clientS1;
    @Autowired
    ClientCertificationS2 clientS2;
    @Autowired
    ClientAuditS4 clientS4;

    @Test
    void bouchonsActifsEtCoherentsAvecLaMaquette() {
        assertThat(clientS1).isInstanceOf(BouchonRegistreIaS1.class);
        assertThat(clientS2).isInstanceOf(BouchonCertificationS2.class);
        assertThat(clientS4).isInstanceOf(BouchonAuditS4.class);

        assertThat(clientS1.lireIa("RADIOSCAN")).get()
                .extracting(ClientRegistreIaS1.InfoIaS1::classeRisque)
                .isEqualTo(ClasseRisqueIa.ELEVE);
        assertThat(clientS1.lireIa("IA-INCONNUE")).isEmpty();

        Instant t = Instant.parse("2026-12-03T10:00:00Z");
        DemandeM2 demande = new DemandeM2(
                "INC-2026-0590", "RADIOSCAN", "CERT-IA-2026-014",
                ClasseRisqueIa.ELEVE, Gravite.GRAVE, "CHU_TETOUAN", t, "Résumé");
        assertThat(clientS2.envoyerIncident(demande).referenceS2()).isEqualTo("DOS-CERT-2026-077");
        assertThat(clientS2.envoyerIncident(demande).referenceS2()).isEqualTo("DOS-CERT-2026-077");

        assertThat(clientS4.rechercherAcces("1042", t.minus(1, ChronoUnit.HOURS), t))
                .isNotEmpty()
                .allSatisfy(a -> assertThat(a.dossierRef()).startsWith("Patient/"));
    }
}

