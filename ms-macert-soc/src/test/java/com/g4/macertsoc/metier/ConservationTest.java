package com.g4.macertsoc.metier;

import com.fasterxml.jackson.databind.JsonNode;
import com.g4.macertsoc.conservation.ServiceConservation;
import com.g4.macertsoc.persistance.depot.AuditM4Depot;
import com.g4.macertsoc.persistance.depot.IncidentDepot;
import com.g4.macertsoc.persistance.entite.Incident;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** T34 · Durées de conservation du §16 : incidents terminés après 5 ans, enquêtes M4 un an après la clôture. */
class ConservationTest extends BaseTestMetier {

    @Autowired
    private ServiceConservation conservation;
    @Autowired
    private IncidentDepot incidents;
    @Autowired
    private AuditM4Depot audits;
    @Autowired
    private TransactionTemplate transaction;

    @Test
    void incidentsTerminesDePlusDe5AnsSupprimesAvecToutCeQuiSYRattache() throws Exception {
        Instant maintenant = horloge.instant();
        horloge.fixer(maintenant.atOffset(ZoneOffset.UTC).minusYears(5).minusDays(2).toInstant());

        String ancienTermine = declarer("HAMECONNAGE", "FAIBLE", null);
        assertThat(poster("/incidents/" + ancienTermine + "/messages", "rssi", Map.of("contenu", "Précision")).statut())
                .isEqualTo(201);
        var envoi = mvc.perform(multipart(API + "/incidents/" + ancienTermine + "/pieces-jointes")
                        .file(new MockMultipartFile("fichier", "trace.log", "text/plain", "ligne".getBytes()))
                        .header("Authorization", "Bearer rssi").header("Idempotency-Key", UUID.randomUUID().toString()))
                .andReturn();
        assertThat(envoi.getResponse().getStatus()).isEqualTo(201);
        assertThat(poster("/incidents/" + ancienTermine + "/fausse-alerte", "analyste",
                Map.of("justification", "Exercice")).statut()).isEqualTo(200);
        String ancienOuvert = declarer("HAMECONNAGE", "FAIBLE", null);

        horloge.fixer(maintenant);
        String recentTermine = declarer("HAMECONNAGE", "FAIBLE", null);
        poster("/incidents/" + recentTermine + "/fausse-alerte", "analyste", Map.of("justification", "Exercice"));
        Path dossier = Path.of("target/test-pieces-jointes", ancienTermine);
        assertThat(dossier).isDirectory();

        long supprimes = conservation.purgerIncidents();

        assertThat(supprimes).isEqualTo(1);
        assertThat(incidents.findByNumero(ancienTermine)).isEmpty();
        assertThat(lire("/incidents/" + ancienTermine, "analyste").statut()).isEqualTo(404);
        assertThat(incidents.findByNumero(ancienOuvert)).as("un incident ouvert n'est jamais supprimé").isPresent();
        assertThat(incidents.findByNumero(recentTermine)).isPresent();
        assertThat(Files.exists(dossier)).as("fichiers des pièces jointes effacés").isFalse();
        assertThat(conservation.purgerIncidents()).isZero();
    }

    @Test
    void enquetesM4SupprimeesUnAnApresLaCloture() throws Exception {
        String ancien = incidentAvecEnquete();
        String recent = incidentAvecEnquete();
        transaction.executeWithoutResult(s -> {
            clore(ancien, horloge.instant().minus(Duration.ofDays(367)));
            clore(recent, horloge.instant().minus(Duration.ofDays(300)));
        });

        assertThat(conservation.purgerAudits()).isEqualTo(1);

        Long idAncien = incidents.findByNumero(ancien).orElseThrow().getId();
        Long idRecent = incidents.findByNumero(recent).orElseThrow().getId();
        assertThat(audits.findByIncidentIdOrderByLanceLeDesc(idAncien)).isEmpty();
        assertThat(audits.findByIncidentIdOrderByLanceLeDesc(idRecent)).hasSize(1);
        JsonNode detail = lire("/incidents/" + ancien, "analyste").corps();
        assertThat(detail.get("historique")).as("l'historique reste (5 ans)").isNotEmpty();
    }

    private String incidentAvecEnquete() throws Exception {
        String numero = declarer("COMPTE_COMPROMIS", "GRAVE", null);
        qualifier(numero, "COMPTE_COMPROMIS", "GRAVE", null);
        Instant fin = horloge.instant();
        assertThat(poster("/incidents/" + numero + "/audits", "analyste", Map.of("compte_uid", "1042",
                "debut", fin.minus(Duration.ofDays(5)).toString(), "fin", fin.toString(), "motif", "Enquête"))
                .statut()).isEqualTo(201);
        return numero;
    }

    private void clore(String numero, Instant date) {
        Incident i = incidents.findByNumero(numero).orElseThrow();
        i.setDateCloture(date);
        incidents.save(i);
    }
}
