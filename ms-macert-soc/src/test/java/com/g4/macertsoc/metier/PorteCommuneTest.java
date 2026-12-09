package com.g4.macertsoc.metier;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Porte commune des alertes (§11) : contrôles, regroupement, suivi par la source, rattachement (§9.8). */
class PorteCommuneTest extends BaseTestMetier {

    private Map<String, Object> alerte(String source, String type, String compte, String cible) {
        Map<String, Object> a = new HashMap<>();
        a.put("source", source);
        a.put("type", type);
        a.put("gravite_estimee", "GRAVE");
        a.put("date_detection", horloge.instant().minusSeconds(120).toString());
        a.put("compte_uid", compte);
        a.put("etablissement_id", "CHU_TETOUAN");
        a.put("cible", cible);
        a.put("description", "140 FSE en 20 min hors horaires");
        a.put("references", List.of("FSE-2026-00412"));
        return a;
    }

    /* ------------------------------------------------------------------ T10 · contrôles */

    @Test
    void controlesDeLaPorteCommune() throws Exception {
        String compte = nouvelUid();
        assertThat(poster("/evenements", "source", alerte("ms-identite-ins", "COMPTE_COMPROMIS", compte, "FSE")).statut())
                .as("source différente du sub").isEqualTo(403);
        assertThat(poster("/evenements", "source", alerte("ms-ia-fraude", "EXPORT_ANORMAL", compte, "FSE")).statut())
                .as("type non autorisé pour la source").isEqualTo(403);
        assertThat(poster("/evenements", "source-inconnue", alerte("ms-inconnu", "COMPTE_COMPROMIS", compte, "FSE")).statut())
                .as("service non inscrit").isEqualTo(403);

        Map<String, Object> vieille = alerte("ms-ia-fraude", "COMPTE_COMPROMIS", compte, "FSE");
        vieille.put("date_detection", horloge.instant().minus(Duration.ofDays(8)).toString());
        assertThat(poster("/evenements", "source", vieille).texte("details/0/field")).isEqualTo("date_detection");
        Map<String, Object> future = alerte("ms-ia-fraude", "COMPTE_COMPROMIS", compte, "FSE");
        future.put("date_detection", horloge.instant().plus(Duration.ofHours(1)).toString());
        assertThat(poster("/evenements", "source", future).statut()).isEqualTo(400);
        assertThat(poster("/evenements", "source", alerte("ms-ia-fraude", "COMPTE_COMPROMIS", compte, "PATIENT:12")).texte(
                "details/0/field")).isEqualTo("cible");
        Map<String, Object> references = alerte("ms-ia-fraude", "COMPTE_COMPROMIS", compte, "FSE");
        references.put("references", new ArrayList<>(Collections.nCopies(21, "FSE-1")));
        assertThat(poster("/evenements", "source", references).statut()).isEqualTo(400);
        Map<String, Object> champInconnu = alerte("ms-ia-fraude", "COMPTE_COMPROMIS", compte, "FSE");
        champInconnu.put("nom_patient", "Ali");
        assertThat(poster("/evenements", "source", champInconnu).statut()).isEqualTo(400);
    }

    /* ------------------------------------------------------------------ T12 · regroupement (§11.5) */

    @Test
    void regroupementParCompteDansLaFenetreDeDeuxHeures() throws Exception {
        String compte = nouvelUid();
        Reponse premiere = poster("/evenements", "source", alerte("ms-ia-fraude", "COMPTE_COMPROMIS", compte, "FSE"));
        assertThat(premiere.statut()).isEqualTo(202);
        assertThat(premiere.corps().get("regroupe").asBoolean()).isFalse();
        String incident = premiere.texte("incident_id");
        JsonNode detail = lire("/incidents/" + incident, "analyste").corps();
        assertThat(detail.get("origine").asText()).isEqualTo("ALERTE");
        assertThat(detail.get("type").asText()).isEqualTo("COMPTE_COMPROMIS");
        assertThat(detail.get("statut").asText()).isEqualTo("DECLARE");
        assertThat(detail.get("compte_uid").asText()).isEqualTo(compte);

        horloge.avancer(Duration.ofMinutes(90));
        Reponse seconde = poster("/evenements", "source-identite",
                alerte("ms-identite-ins", "ECHECS_CONNEXION", compte, "COMPTE"));
        assertThat(seconde.corps().get("regroupe").asBoolean()).isTrue();
        assertThat(seconde.texte("incident_id")).isEqualTo(incident);
        assertThat(lire("/incidents/" + incident, "analyste").corps().get("evenements")).hasSize(2);

        horloge.avancer(Duration.ofHours(2).plusMinutes(1));
        Reponse horsFenetre = poster("/evenements", "source", alerte("ms-ia-fraude", "USURPATION", compte, "FSE"));
        assertThat(horsFenetre.corps().get("regroupe").asBoolean()).isFalse();
        assertThat(horsFenetre.texte("incident_id")).isNotEqualTo(incident);
    }

    @Test
    void regroupementParCibleIdentifieeSeulement() throws Exception {
        String ip = "IP:185.0.0." + (int) (Math.random() * 250);
        String a = poster("/evenements", "source-identite", alerte("ms-identite-ins", "CONNEXIONS_MASSIVES", null, ip))
                .texte("incident_id");
        Reponse b = poster("/evenements", "source-identite", alerte("ms-identite-ins", "CONNEXIONS_MASSIVES", null, ip));
        assertThat(b.texte("incident_id")).isEqualTo(a);

        // ms-citizen-multilingual (G2) est désactivée depuis V5 : réactivée le temps du test.
        assertThat(activer("ms-citizen-multilingual", true)).isEqualTo(200);
        try {
            String c = poster("/evenements", "source-citoyen", alerte("ms-citizen-multilingual", "ABUS_PORTAIL", null, "PORTAIL"))
                    .texte("incident_id");
            Reponse d = poster("/evenements", "source-citoyen", alerte("ms-citizen-multilingual", "ABUS_PORTAIL", null, "PORTAIL"));
            assertThat(d.texte("incident_id")).as("« PORTAIL » seul ne suffit pas").isNotEqualTo(c);
            assertThat(lire("/incidents/" + c, "analyste").texte("type")).isEqualTo("INDISPONIBILITE");
        } finally {
            activer("ms-citizen-multilingual", false);
        }
    }

    @Test
    void unIncidentTermineNeRegroupePlus() throws Exception {
        String compte = nouvelUid();
        String incident = poster("/evenements", "source", alerte("ms-ia-fraude", "COMPTE_COMPROMIS", compte, "FSE"))
                .texte("incident_id");
        poster("/incidents/" + incident + "/fausse-alerte", "analyste", Map.of("justification", "Campagne de test"));
        Reponse apres = poster("/evenements", "source", alerte("ms-ia-fraude", "COMPTE_COMPROMIS", compte, "FSE"));
        assertThat(apres.texte("incident_id")).isNotEqualTo(incident);
    }

    @Test
    void renvoiAvecLaMemeCleNeCreePasDeDoublon() throws Exception {
        String cle = "ALERTE-" + UUID.randomUUID();
        String corps = json.writeValueAsString(alerte("ms-ia-fraude", "COMPTE_COMPROMIS", nouvelUid(), "FSE"));
        var requete1 = post(API + "/evenements").header("Authorization", "Bearer source").header("Idempotency-Key", cle)
                .contentType("application/json").content(corps);
        var requete2 = post(API + "/evenements").header("Authorization", "Bearer source").header("Idempotency-Key", cle)
                .contentType("application/json").content(corps);
        String premier = mvc.perform(requete1).andReturn().getResponse().getContentAsString();
        String second = mvc.perform(requete2).andReturn().getResponse().getContentAsString();
        assertThat(second).isEqualTo(premier);
    }

    /* ------------------------------------------------------------------ §11.3 · suivi par la source */

    @Test
    void uneSourceNeLitQueSesAlertes() throws Exception {
        Reponse r = poster("/evenements", "source", alerte("ms-ia-fraude", "COMPTE_COMPROMIS", nouvelUid(), "FSE"));
        String id = r.texte("evenement_id");
        assertThat(id).matches("EVT-\\d{4}-\\d{5,}");
        Reponse suivi = lire("/evenements/" + id, "source");
        assertThat(suivi.statut()).isEqualTo(200);
        assertThat(suivi.corps().fieldNames()).toIterable()
                .containsExactlyInAnyOrder("evenement_id", "source", "type", "recu_le", "incident_id", "statut_incident");
        assertThat(lire("/evenements/" + id, "source-identite").statut()).isEqualTo(404);
        assertThat(lire("/evenements/" + id, "analyste").texte("description")).contains("140 FSE");

        JsonNode page = lire("/evenements?source=ms-ia-fraude&size=100", "analyste").corps();
        assertThat(page.get("content").findValuesAsText("evenement_id")).contains(id);
        page.get("content").forEach(e -> assertThat(e.get("source").asText()).isEqualTo("ms-ia-fraude"));
    }

    /* ------------------------------------------------------------------ T14 · rattacher, détacher */

    @Test
    void rattacherEtDetacherUneAlerte() throws Exception {
        String a = poster("/evenements", "source", alerte("ms-ia-fraude", "COMPTE_COMPROMIS", nouvelUid(), "FSE"))
                .texte("incident_id");
        Reponse b = poster("/evenements", "source", alerte("ms-ia-fraude", "COMPTE_COMPROMIS", nouvelUid(), "FSE"));
        String evenement = b.texte("evenement_id");
        String incidentB = b.texte("incident_id");

        Reponse rattache = poster("/incidents/" + a + "/evenements/" + evenement, "analyste", null);
        assertThat(rattache.statut()).isEqualTo(200);
        assertThat(rattache.texte("incident_id")).isEqualTo(a);
        assertThat(lire("/incidents/" + a, "analyste").corps().get("evenements")).hasSize(2);
        assertThat(lire("/incidents/" + incidentB, "analyste").corps().get("historique").findValuesAsText("libelle"))
                .anyMatch(l -> l.contains("déplacée vers l'incident " + a));

        Reponse detache = supprimer("/incidents/" + a + "/evenements/" + evenement, "analyste");
        assertThat(detache.statut()).isEqualTo(200);
        String nouveau = detache.texte("incident_id");
        assertThat(nouveau).isNotIn(a, incidentB);
        assertThat(statutDe(nouveau)).isEqualTo("DECLARE");
        assertThat(supprimer("/incidents/" + a + "/evenements/" + evenement, "analyste").statut())
                .as("l'alerte n'est plus dans cet incident").isEqualTo(404);

        poster("/incidents/" + a + "/fausse-alerte", "analyste", Map.of("justification", "x"));
        assertThat(poster("/incidents/" + a + "/evenements/" + evenement, "analyste", null).code())
                .as("incident cible terminé").isEqualTo("TRANSITION_INTERDITE");
        String premierDeA = lire("/incidents/" + a, "analyste").corps().get("evenements").get(0).asText();
        assertThat(poster("/incidents/" + nouveau + "/evenements/" + premierDeA, "analyste", null).code())
                .as("l'alerte ne quitte pas un incident terminé").isEqualTo("TRANSITION_INTERDITE");
    }

    /* ------------------------------------------------------------------ T28 · source désactivée */

    @Test
    void seulesLesSourcesDeG1EtG4SontActivesAuDepart() throws Exception {
        JsonNode sources = lire("/admin/sources", "admin").corps();
        java.util.Map<String, Boolean> actives = new java.util.HashMap<>();
        sources.findParents("service").forEach(s -> actives.put(s.get("service").asText(), s.get("active").asBoolean()));
        // Les tests réactivent parfois ms-citizen-multilingual, puis la désactivent de nouveau.
        assertThat(actives).containsEntry("ms-identite-ins", true).containsEntry("ms-ia-fraude", true)
                .containsEntry("ms-mdp-clinique", true)
                .containsEntry("ms-pharmacy-sentinel", false).containsEntry("entrepot-omop", false)
                .containsEntry("ms-health-data-exchange", false);
    }

    @Test
    void uneSourceDesactiveeEstRefusee() throws Exception {
        String compte = nouvelUid();
        // ms-citizen-multilingual (G2) est désactivée par V5 : refusée tant que le super admin ne la réactive pas.
        assertThat(poster("/evenements", "source-citoyen",
                alerte("ms-citizen-multilingual", "HAMECONNAGE", compte, "ALERTE_PUBLIQUE:ALR-1")).statut())
                .isEqualTo(403);
        assertThat(activer("ms-citizen-multilingual", true)).isEqualTo(200);
        try {
            assertThat(poster("/evenements", "source-citoyen",
                    alerte("ms-citizen-multilingual", "HAMECONNAGE", compte, "ALERTE_PUBLIQUE:ALR-1")).statut()).isEqualTo(202);
            JsonNode citoyen = lire("/admin/sources", "admin").corps().findParents("service").stream()
                    .filter(s -> s.get("service").asText().equals("ms-citizen-multilingual")).findFirst().orElseThrow();
            assertThat(citoyen.get("active").asBoolean()).isTrue();
            assertThat(citoyen.get("derniere_alerte").asText()).as("date de la dernière alerte reçue").isNotBlank();
        } finally {
            activer("ms-citizen-multilingual", false);
        }
    }

    private int activer(String service, boolean active) throws Exception {
        return remplacer("/admin/sources/" + service, "admin", Map.of("active", active)).statut();
    }
}
