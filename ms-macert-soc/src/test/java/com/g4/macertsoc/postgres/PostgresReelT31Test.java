package com.g4.macertsoc.postgres;

import com.fasterxml.jackson.databind.JsonNode;
import com.g4.macertsoc.conservation.ServiceConservation;
import com.g4.macertsoc.metier.BaseTestMetier;
import com.g4.macertsoc.persistance.depot.IncidentDepot;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T31 · Mêmes parcours que les tests H2, mais sur un vrai PostgreSQL 16 (Testcontainers) : migrations Flyway
 * validées par Hibernate, séquences natives, colonnes JSON en TEXT, verrou optimiste sous concurrence,
 * suppression SQL native de la conservation (§16).
 * <p>Ignorés automatiquement quand Docker n'est pas disponible ({@code disabledWithoutDocker}).</p>
 */
@Testcontainers(disabledWithoutDocker = true)
class PostgresReelT31Test extends BaseTestMetier {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16")
            .withDatabaseName("macert_soc").withUsername("macert").withPassword("macert-test");

    @DynamicPropertySource
    static void base(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        r.add("spring.datasource.username", POSTGRES::getUsername);
        r.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    ServiceConservation conservation;
    @Autowired
    IncidentDepot incidents;

    @Test
    void migrationsFlywayAppliqueesEtSchemaValide() {
        assertThat(jdbc.queryForObject("select version()", String.class)).startsWith("PostgreSQL 16");
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where success", Integer.class))
                .isGreaterThanOrEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from source", Integer.class)).as("V2 : sources initiales").isEqualTo(7);
    }

    @Test
    void parcoursCompletDeLaDeclarationALaCloture() throws Exception {
        String numero = declarer("COMPTE_COMPROMIS", "GRAVE", null);
        assertThat(numero).matches("INC-\\d{4}-\\d{4}");
        qualifier(numero, "COMPTE_COMPROMIS", "GRAVE", null);

        Instant fin = horloge.instant();
        Reponse audit = poster("/incidents/" + numero + "/audits", "analyste", Map.of("compte_uid", "1042",
                "debut", fin.minus(Duration.ofDays(3)).toString(), "fin", fin.toString(), "motif", "Soupçon"));
        assertThat(audit.statut()).isEqualTo(201);
        assertThat(lire("/incidents/" + numero + "/audits", "analyste").corps().get(0).get("acces"))
                .as("accès M4 relus depuis la colonne TEXT").isNotEmpty();

        Reponse reco = poster("/incidents/" + numero + "/recommandations", "analyste", Map.of(
                "destinataire_type", "GROUPE", "groupe", "G1", "service", "ms-identite-ins", "action", "Suspendre le compte"));
        assertThat(reco.statut()).isEqualTo(201);
        assertThat(poster("/recommandations/" + reco.texte("id") + "/confirmation", "referent",
                Map.of("statut", "CONFIRMEE", "commentaire", "Fait")).statut()).isEqualTo(200);
        Reponse close = poster("/incidents/" + numero + "/cloture", "analyste", Map.of("cause_racine", "Mot de passe",
                "mesures", "OTP", "lecons", "Former", "notification_cndp", false, "signalement_macert_national", true));
        assertThat(close.texte("statut")).isEqualTo("CLOS");

        JsonNode detail = lire("/incidents/" + numero, "analyste").corps();
        assertThat(detail.get("historique").size()).isGreaterThanOrEqualTo(5);
        assertThat(lire("/indicateurs", "analyste").corps().at("/obligations/signalements_macert_national").asLong())
                .isGreaterThanOrEqualTo(1);
        assertThat(lire("/indicateurs/rapport.pdf", "analyste").octets()).startsWith("%PDF".getBytes());
    }

    @Test
    void alertesSimultaneesDUnMemeCompteToutesAcceptees() throws Exception {
        String compte = nouvelUid();
        var executeur = Executors.newFixedThreadPool(6);
        try {
            List<Callable<Reponse>> envois = new ArrayList<>();
            for (int k = 0; k < 6; k++) {
                envois.add(() -> poster("/evenements", "source", alerte(compte)));
            }
            Set<String> incidentsCrees = ConcurrentHashMap.newKeySet();
            for (var f : executeur.invokeAll(envois)) {
                Reponse r = f.get();
                assertThat(r.statut()).as("aucune alerte perdue : " + r).isEqualTo(202);
                incidentsCrees.add(r.texte("incident_id"));
            }
            assertThat(incidentsCrees).isNotEmpty();
        } finally {
            executeur.shutdownNow();
        }
    }

    @Test
    void conservationEnSqlNatif() throws Exception {
        Instant maintenant = horloge.instant();
        horloge.fixer(maintenant.atOffset(ZoneOffset.UTC).minusYears(5).minusDays(1).toInstant());
        String ancien = declarer("HAMECONNAGE", "FAIBLE", null);
        poster("/incidents/" + ancien + "/messages", "rssi", Map.of("contenu", "Précision"));
        poster("/incidents/" + ancien + "/fausse-alerte", "analyste", Map.of("justification", "Exercice"));
        horloge.fixer(maintenant);

        long supprimes = 0;
        long lot;
        do {
            lot = conservation.purgerIncidents();
            supprimes += lot;
        } while (lot == ServiceConservation.LOT);

        assertThat(supprimes).isGreaterThanOrEqualTo(1);
        assertThat(incidents.findByNumero(ancien)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from historique h left join incident i on i.id = h.incident_id "
                + "where i.id is null", Integer.class)).as("aucun historique orphelin").isZero();
    }

    private Map<String, Object> alerte(String compte) {
        Map<String, Object> a = new HashMap<>();
        a.put("source", "ms-ia-fraude");
        a.put("type", "COMPTE_COMPROMIS");
        a.put("gravite_estimee", "GRAVE");
        a.put("date_detection", horloge.instant().minusSeconds(60).toString());
        a.put("compte_uid", compte);
        a.put("etablissement_id", "CHU_TETOUAN");
        a.put("cible", "FSE");
        a.put("description", "Rafale de FSE");
        a.put("references", List.of());
        return a;
    }
}
