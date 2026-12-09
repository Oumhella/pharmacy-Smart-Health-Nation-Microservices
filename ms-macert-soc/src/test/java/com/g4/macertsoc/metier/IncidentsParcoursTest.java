package com.g4.macertsoc.metier;

import com.fasterxml.jackson.databind.JsonNode;
import com.g4.macertsoc.incidents.ServiceIncidents;
import com.g4.macertsoc.m2.ServiceM2;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/** Parcours complet d'un incident, de la déclaration à la clôture (§9, §10.2, §10.5, §12). */
class IncidentsParcoursTest extends BaseTestMetier {

    @Autowired
    ServiceIncidents serviceIncidents;
    @Autowired
    ServiceM2 serviceM2;

    /* ------------------------------------------------------------------ T9 · déclaration */

    @Test
    void declarationPrendLEtablissementDuJetonEtCalculeLEcheance() throws Exception {
        Instant maintenant = horloge.instant();
        Reponse r = poster("/incidents", "rssi", Map.of("type", "RANCONGICIEL", "titre", "Postes chiffrés",
                "description", "12 postes chiffrés", "date_detection", maintenant.minusSeconds(3600).toString(),
                "gravite_estimee", "GRAVE"));
        assertThat(r.statut()).isEqualTo(201);
        assertThat(r.texte("numero")).matches("INC-\\d{4}-\\d{4,}");
        assertThat(r.texte("statut")).isEqualTo("DECLARE");
        assertThat(r.texte("etablissement_id")).isEqualTo("CHU_TETOUAN");
        assertThat(Instant.parse(r.texte("echeance_qualification"))).isEqualTo(maintenant.plus(Duration.ofHours(4)));
        assertThat(r.resultat.getResponse().getHeader("Location")).endsWith("/incidents/" + r.texte("numero"));

        Reponse critique = poster("/incidents", "rssi", Map.of("type", "CYBERATTAQUE", "titre", "Attaque",
                "description", "DDoS", "date_detection", maintenant.toString(), "gravite_estimee", "CRITIQUE"));
        assertThat(Instant.parse(critique.texte("echeance_qualification"))).isEqualTo(maintenant.plus(Duration.ofMinutes(30)));
    }

    @Test
    void declarationValidee() throws Exception {
        String date = horloge.instant().toString();
        assertThat(poster("/incidents", "rssi", Map.of("type", "RANCONGICIEL", "titre", "x", "description", "y",
                "date_detection", date, "gravite_estimee", "GRAVE", "ia_id", "RADIOSCAN")).code())
                .isEqualTo("VALIDATION_ERROR");
        assertThat(poster("/incidents", "rssi", Map.of("type", "RANCONGICIEL", "titre", "x", "description", "y",
                "date_detection", horloge.instant().plus(Duration.ofDays(1)).toString(), "gravite_estimee", "GRAVE"))
                .statut()).isEqualTo(400);
        assertThat(poster("/incidents", "rssi", Map.of("type", "RANCONGICIEL", "titre", "x".repeat(201),
                "description", "y", "date_detection", date, "gravite_estimee", "GRAVE")).statut()).isEqualTo(400);
        assertThat(poster("/incidents", "rssi", Map.of("type", "RANCONGICIEL", "titre", "x", "description", "y",
                "date_detection", date, "gravite_estimee", "GRAVE", "etablissement_id", "CHU_FES")).statut())
                .as("etablissement_id n'est jamais lu dans le corps").isEqualTo(400);
    }

    /* ------------------------------------------------------------------ T11 · consultation cloisonnée */

    @Test
    void unRssiNeVoitQueSonEtablissement() throws Exception {
        String numero = declarer("HAMECONNAGE", "MOYEN", null);
        assertThat(lire("/incidents/" + numero, "rssi").statut()).isEqualTo(200);
        Reponse autre = lire("/incidents/" + numero, "rssi-fes");
        assertThat(autre.statut()).isEqualTo(404);
        assertThat(autre.code()).isEqualTo("INCIDENT_INCONNU");
        assertThat(lire("/incidents/INC-1999-9999", "analyste").code()).isEqualTo("INCIDENT_INCONNU");

        JsonNode page = lire("/incidents?size=100", "rssi-fes").corps();
        page.get("content").forEach(i -> assertThat(i.get("etablissement_id").asText()).isEqualTo("CHU_FES"));
        assertThat(lire("/incidents?etablissement=CHU_TETOUAN", "rssi-fes").statut()).isEqualTo(403);

        JsonNode filtre = lire("/incidents?etablissement=CHU_TETOUAN&type=HAMECONNAGE&statut=DECLARE&size=100"
                + "&sort=date_declaration,desc", "analyste").corps();
        assertThat(filtre.get("total").asLong()).isPositive();
        assertThat(filtre.get("content").findValuesAsText("numero")).contains(numero);
        assertThat(lire("/incidents?sort=titre", "analyste").statut()).isEqualTo(400);
        assertThat(lire("/incidents?size=500", "analyste").statut()).isEqualTo(400);
    }

    /* ------------------------------------------------------------------ T13 · assignation (D23) */

    @Test
    void assignationVerifieeChezG1() throws Exception {
        String numero = declarer("FUITE_DONNEES", "GRAVE", null);
        Reponse soi = poster("/incidents/" + numero + "/assignation", "analyste", null);
        assertThat(soi.statut()).isEqualTo(200);
        assertThat(soi.texte("analyste")).isEqualTo("2210");

        Reponse autre = poster("/incidents/" + numero + "/assignation", "analyste", Map.of("analyste_uid", "2215"));
        assertThat(autre.texte("analyste")).isEqualTo("2215");
        assertThat(poster("/incidents/" + numero + "/assignation", "analyste", Map.of("analyste_uid", "2218")).code())
                .as("compte inactif").isEqualTo("VALIDATION_ERROR");
        assertThat(poster("/incidents/" + numero + "/assignation", "analyste", Map.of("analyste_uid", "1187")).code())
                .as("pas ANALYSTE_CERT").isEqualTo("VALIDATION_ERROR");
        assertThat(poster("/incidents/" + numero + "/assignation", "analyste", Map.of("analyste_uid", "77777")).code())
                .as("inconnu chez G1").isEqualTo("VALIDATION_ERROR");

        JsonNode historique = lire("/incidents/" + numero, "analyste").corps().get("historique");
        assertThat(historique.findValuesAsText("libelle")).anyMatch(l -> l.contains("réassigné"));

        JsonNode analystes = lire("/analystes", "analyste").corps();
        assertThat(analystes.findValuesAsText("uid")).containsExactly("2210", "2215");
    }

    /* ------------------------------------------------------------------ T15, T18, T20 · qualification, M2, décision S2 */

    @Test
    void qualificationIaGraveDeclencheM2PuisDecisionS2() throws Exception {
        String numero = declarer("INCIDENT_IA", "GRAVE", "RADIOSCAN");
        Reponse q = poster("/incidents/" + numero + "/qualification", "analyste", Map.of("type", "INCIDENT_IA",
                "gravite", "GRAVE", "ia_id", "RADIOSCAN", "certificat_id", "CERT-IA-2026-014",
                "perimetre", "Radiologie", "justification", "Erreurs confirmées"));
        assertThat(q.statut()).isEqualTo(200);
        assertThat(q.texte("statut")).isEqualTo("QUALIFIE");
        assertThat(q.texte("notification_m2")).isEqualTo("EN_ATTENTE");
        assertThat(poster("/incidents/" + numero + "/qualification", "analyste", Map.of("type", "INCIDENT_IA",
                "gravite", "GRAVE", "justification", "bis")).code()).isEqualTo("TRANSITION_INTERDITE");

        serviceM2.envoyerEnAttente();
        Reponse m2 = lire("/incidents/" + numero + "/notifications-m2", "admin");
        assertThat(m2.statut()).isEqualTo(200);
        assertThat(m2.texte("statut")).isEqualTo("ACQUITTE");
        assertThat(m2.texte("classe_risque")).isEqualTo("ELEVE");
        assertThat(m2.corps().get("tentatives").asInt()).isEqualTo(1);
        String reference = m2.texte("reference_s2");
        assertThat(reference).startsWith("DOS-CERT-");
        assertThat(poster("/incidents/" + numero + "/notifications-m2/renvoi", "analyste", null).code())
                .as("relance seulement après ECHEC").isEqualTo("TRANSITION_INTERDITE");

        // T20 : retour de S2
        Map<String, Object> decision = Map.of("reference_s2", "DOS-INCONNU", "ia_id", "RADIOSCAN",
                "decision", "SUSPENDU", "date_decision", horloge.instant().toString());
        assertThat(poster("/incidents/" + numero + "/decisions-s2", "s2", decision).code())
                .isEqualTo("REFERENCE_S2_INCONNUE");
        Reponse d1 = poster("/incidents/" + numero + "/decisions-s2", "s2", Map.of("reference_s2", reference,
                "ia_id", "RADIOSCAN", "decision", "EN_EXAMEN", "date_decision", horloge.instant().toString()));
        assertThat(d1.statut()).isEqualTo(200);
        assertThat(d1.texte("decision_s2")).isEqualTo("EN_EXAMEN");
        Reponse d2 = poster("/incidents/" + numero + "/decisions-s2", "s2", Map.of("reference_s2", reference,
                "ia_id", "RADIOSCAN", "decision", "SUSPENDU", "commentaire", "Nouvelle évaluation",
                "date_decision", horloge.instant().plusSeconds(60).toString()));
        assertThat(d2.texte("decision_s2")).isEqualTo("SUSPENDU");
        assertThat(poster("/incidents/" + numero + "/decisions-s2", "source", Map.of("reference_s2", reference,
                "ia_id", "RADIOSCAN", "decision", "RETIRE", "date_decision", horloge.instant().toString())).statut())
                .isEqualTo(403);

        JsonNode detail = lire("/incidents/" + numero, "analyste").corps();
        assertThat(detail.get("statut").asText()).as("la décision ne change pas le statut").isEqualTo("QUALIFIE");
        assertThat(detail.get("decision_s2").asText()).isEqualTo("SUSPENDU");
        assertThat(detail.get("decisions_s2")).hasSize(2);
        assertThat(detail.get("historique").findValuesAsText("libelle")).anyMatch(l -> l.contains("SUSPENDU"));
    }

    @Test
    void qualificationSansConditionsM2() throws Exception {
        String numero = declarer("INCIDENT_IA", "MOYEN", "DERMASCAN");
        Reponse q = poster("/incidents/" + numero + "/qualification", "analyste", Map.of("type", "INCIDENT_IA",
                "gravite", "MOYEN", "justification", "Impact limité"));
        assertThat(q.texte("notification_m2")).isEqualTo("NON_APPLICABLE");
        String autre = declarer("RANCONGICIEL", "GRAVE", null);
        assertThat(poster("/incidents/" + autre + "/qualification", "analyste", Map.of("type", "RANCONGICIEL",
                "gravite", "GRAVE", "ia_id", "RADIOSCAN", "justification", "x")).code()).isEqualTo("VALIDATION_ERROR");
    }

    /* ------------------------------------------------------------------ T17 · retard de qualification */

    @Test
    void incidentNonQualifieDansLeDelaiEstSignale() throws Exception {
        String numero = declarer("AUTRE", "CRITIQUE", null);
        horloge.avancer(Duration.ofMinutes(31));
        assertThat(serviceIncidents.marquerRetards()).isPositive();
        JsonNode detail = lire("/incidents/" + numero, "rssi").corps();
        assertThat(detail.get("en_retard").asBoolean()).isTrue();
        assertThat(detail.get("historique").findValuesAsText("libelle"))
                .anyMatch(l -> l.startsWith("Délai de qualification dépassé"));
        assertThat(lire("/incidents?en_retard=true&size=100", "analyste").corps().get("content")
                .findValuesAsText("numero")).contains(numero);
        assertThat(serviceIncidents.marquerRetards()).as("une seule fois").isZero();
    }

    /* ------------------------------------------------------------------ T19 · fausse alerte */

    @Test
    void fausseAlerteDepuisDeclareUniquement() throws Exception {
        String numero = declarer("HAMECONNAGE", "FAIBLE", null);
        assertThat(poster("/incidents/" + numero + "/fausse-alerte", "analyste", Map.of()).statut()).isEqualTo(400);
        Reponse r = poster("/incidents/" + numero + "/fausse-alerte", "analyste",
                Map.of("justification", "Test de sensibilisation interne"));
        assertThat(r.statut()).isEqualTo(200);
        assertThat(r.texte("statut")).isEqualTo("FAUSSE_ALERTE");
        assertThat(poster("/incidents/" + numero + "/assignation", "analyste", null).code())
                .isEqualTo("TRANSITION_INTERDITE");
        assertThat(poster("/incidents/" + numero + "/messages", "rssi", Map.of("contenu", "?")).code())
                .isEqualTo("TRANSITION_INTERDITE");

        String qualifie = declarer("HAMECONNAGE", "FAIBLE", null);
        qualifier(qualifie, "HAMECONNAGE", "FAIBLE", null);
        assertThat(poster("/incidents/" + qualifie + "/fausse-alerte", "analyste", Map.of("justification", "x")).code())
                .isEqualTo("TRANSITION_INTERDITE");
    }

    /* ------------------------------------------------------------------ T22 · enquête M4 */

    @Test
    void enqueteM4ReserveeAuCert() throws Exception {
        String numero = declarer("COMPTE_COMPROMIS", "GRAVE", null);
        Instant fin = horloge.instant();
        Map<String, Object> demande = Map.of("compte_uid", "1042", "debut", fin.minus(Duration.ofDays(5)).toString(),
                "fin", fin.toString(), "motif", "Soupçon de compte compromis");
        assertThat(poster("/incidents/" + numero + "/audits", "analyste", demande).code())
                .as("qualifier d'abord").isEqualTo("TRANSITION_INTERDITE");
        qualifier(numero, "COMPTE_COMPROMIS", "GRAVE", null);

        assertThat(poster("/incidents/" + numero + "/audits", "analyste", Map.of("compte_uid", "1042",
                "debut", fin.minus(Duration.ofDays(40)).toString(), "fin", fin.toString(), "motif", "x")).code())
                .isEqualTo("PERIODE_TROP_LONGUE");
        Reponse audit = poster("/incidents/" + numero + "/audits", "analyste", demande);
        assertThat(audit.statut()).isEqualTo(201);
        assertThat(audit.texte("audit_id")).startsWith("AUD-");
        assertThat(audit.corps().get("nb_resultats").asInt()).isEqualTo(20);
        assertThat(audit.corps().get("acces").get(0).get("dossier_ref").asText()).startsWith("Patient/");
        assertThat(statutDe(numero)).isEqualTo("EN_TRAITEMENT");
        assertThat(lire("/incidents/" + numero + "/audits", "analyste").corps()).hasSize(1);

        JsonNode vueRssi = lire("/incidents/" + numero, "rssi").corps();
        assertThat(vueRssi.get("audits")).isEmpty();
        assertThat(vueRssi.get("notification_m2").isNull()).isTrue();
        assertThat(vueRssi.get("historique").findValuesAsText("libelle")).noneMatch(l -> l.contains("M4"));
        assertThat(lire("/incidents/" + numero, "analyste").corps().get("historique").findValuesAsText("libelle"))
                .anyMatch(l -> l.contains("Enquête M4"));
    }

    /* ------------------------------------------------------------------ T24, T26, T25 · recommandations et clôture */

    @Test
    void recommandationsConfirmeesPuisCloture() throws Exception {
        String numero = declarer("COMPTE_COMPROMIS", "GRAVE", null);
        qualifier(numero, "COMPTE_COMPROMIS", "GRAVE", null);

        Reponse reco = poster("/incidents/" + numero + "/recommandations", "analyste", Map.of(
                "destinataire_type", "GROUPE", "groupe", "G1", "service", "ms-identite-ins",
                "action", "Suspendre le compte 3305 et révoquer ses jetons"));
        assertThat(reco.statut()).isEqualTo(201);
        String id = reco.texte("id");
        assertThat(Instant.parse(reco.texte("echeance"))).as("§12.5 : 24 h pour GRAVE")
                .isEqualTo(horloge.instant().plus(Duration.ofHours(24)));
        assertThat(statutDe(numero)).isEqualTo("EN_ATTENTE_CONFIRMATION");

        Reponse recoEtab = poster("/incidents/" + numero + "/recommandations", "analyste", Map.of(
                "destinataire_type", "ETABLISSEMENT", "etablissement_id", "CHU_TETOUAN", "action", "Isoler le poste"));
        String idEtab = recoEtab.texte("id");
        assertThat(poster("/incidents/" + numero + "/recommandations", "analyste", Map.of(
                "destinataire_type", "ETABLISSEMENT", "groupe", "G1", "action", "x")).code()).isEqualTo("VALIDATION_ERROR");

        // Clôture impossible tant qu'une recommandation est ouverte
        Map<String, Object> cloture = Map.of("cause_racine", "Mot de passe réutilisé", "mesures", "OTP obligatoire",
                "lecons", "Former les médecins", "notification_cndp", true, "signalement_macert_national", false);
        assertThat(poster("/incidents/" + numero + "/cloture", "analyste", cloture).code())
                .isEqualTo("RECOMMANDATIONS_NON_CONFIRMEES");

        // Cloisonnement des recommandations (§12.2)
        JsonNode vueReferent = lire("/recommandations?size=100", "referent").corps();
        assertThat(vueReferent.get("content").findValuesAsText("id")).contains(id).doesNotContain(idEtab);
        assertThat(vueReferent.get("content").get(0).get("commentaire").isNull()).isTrue();
        JsonNode vueRssi = lire("/recommandations?size=100", "rssi").corps();
        assertThat(vueRssi.get("content").findValuesAsText("id")).contains(idEtab).doesNotContain(id);
        assertThat(lire("/recommandations/" + id, "rssi").code()).isEqualTo("RECOMMANDATION_INCONNUE");
        assertThat(lire("/recommandations/" + idEtab, "rssi-fes").statut()).isEqualTo(404);
        assertThat(lire("/recommandations?size=100", "patient").statut()).isEqualTo(403);

        // Blocage, puis modification par l'analyste, puis confirmation
        assertThat(poster("/recommandations/" + id + "/confirmation", "referent", Map.of("statut", "CONFIRMEE")).statut())
                .as("commentaire obligatoire").isEqualTo(400);
        Reponse bloquee = poster("/recommandations/" + id + "/confirmation", "referent",
                Map.of("statut", "BLOQUEE", "commentaire", "Compte introuvable"));
        assertThat(bloquee.texte("statut")).isEqualTo("BLOQUEE");
        assertThat(statutDe(numero)).isEqualTo("EN_TRAITEMENT");
        Reponse modifiee = modifier("/recommandations/" + id, "analyste",
                Map.of("action", "Suspendre le compte 3306", "echeance", horloge.instant().plus(Duration.ofHours(6)).toString()));
        assertThat(modifiee.texte("statut")).isEqualTo("A_FAIRE");
        assertThat(statutDe(numero)).isEqualTo("EN_ATTENTE_CONFIRMATION");
        assertThat(modifier("/recommandations/" + id, "analyste", Map.of("statut", "ANNULEE")).statut()).isEqualTo(400);
        Reponse confirmee = poster("/recommandations/" + id + "/confirmation", "referent",
                Map.of("statut", "CONFIRMEE", "commentaire", "Compte suspendu à 21:15"));
        assertThat(confirmee.texte("confirme_par")).isEqualTo("2047");
        assertThat(lire("/recommandations/" + id, "referent").texte("commentaire")).isEqualTo("Compte suspendu à 21:15");
        assertThat(poster("/recommandations/" + id + "/confirmation", "referent",
                Map.of("statut", "BLOQUEE", "commentaire", "x")).code()).isEqualTo("TRANSITION_INTERDITE");

        // La recommandation à l'établissement est annulée par l'analyste : elle ne peut plus être confirmée
        Reponse annulee = modifier("/recommandations/" + idEtab, "analyste",
                Map.of("statut", "ANNULEE", "commentaire", "Poste déjà isolé"));
        assertThat(annulee.texte("statut")).isEqualTo("ANNULEE");
        assertThat(poster("/recommandations/" + idEtab + "/confirmation", "rssi",
                Map.of("statut", "CONFIRMEE", "commentaire", "ok")).code()).isEqualTo("TRANSITION_INTERDITE");

        Reponse close = poster("/incidents/" + numero + "/cloture", "analyste", cloture);
        assertThat(close.statut()).isEqualTo(200);
        assertThat(close.texte("statut")).isEqualTo("CLOS");
        JsonNode detail = lire("/incidents/" + numero, "rssi").corps();
        assertThat(detail.get("cloture").get("notification_cndp").asBoolean()).isTrue();
        assertThat(detail.get("recommandations").findValuesAsText("id")).containsExactly(idEtab);
        assertThat(poster("/incidents/" + numero + "/recommandations", "analyste", Map.of(
                "destinataire_type", "GROUPE", "groupe", "G1", "service", "ms-identite-ins", "action", "x")).code())
                .isEqualTo("TRANSITION_INTERDITE");
    }

    @Test
    void recommandationsEnRetard() throws Exception {
        String numero = declarer("INDISPONIBILITE", "CRITIQUE", null);
        qualifier(numero, "INDISPONIBILITE", "CRITIQUE", null);
        String id = poster("/incidents/" + numero + "/recommandations", "analyste", Map.of(
                "destinataire_type", "GROUPE", "groupe", "G1", "service", "ms-identite-ins",
                "action", "Bloquer l'IP")).texte("id");
        horloge.avancer(Duration.ofHours(3));
        assertThat(lire("/recommandations/" + id, "analyste").corps().get("en_retard").asBoolean()).isTrue();
        assertThat(lire("/recommandations?en_retard=true&size=100", "analyste").corps().get("content")
                .findValuesAsText("id")).contains(id);
    }

    /* ------------------------------------------------------------------ T21 · messages */

    @Test
    void echangesEntreRssiEtAnalyste() throws Exception {
        String numero = declarer("CYBERATTAQUE", "MOYEN", null);
        assertThat(poster("/incidents/" + numero + "/messages", "rssi", Map.of("contenu", "Faut-il couper le réseau ?"))
                .statut()).isEqualTo(201);
        Reponse reponse = poster("/incidents/" + numero + "/messages", "analyste", Map.of("contenu", "Oui, isolez."));
        assertThat(reponse.texte("role")).isEqualTo("ANALYSTE_CERT");
        JsonNode fil = lire("/incidents/" + numero + "/messages", "rssi").corps();
        assertThat(fil).hasSize(2);
        assertThat(fil.get(0).get("auteur").asText()).isEqualTo("1187");
        assertThat(fil.get(0).get("role").asText()).isEqualTo("DECLARANT_HOPITAL");
        assertThat(lire("/incidents/" + numero + "/messages", "rssi-fes").statut()).isEqualTo(404);
        assertThat(poster("/incidents/" + numero + "/messages", "rssi", Map.of("contenu", " ")).statut()).isEqualTo(400);
    }

    /* ------------------------------------------------------------------ T23 · pièces jointes */

    @Test
    void piecesJointesStockeesHorsBaseAvecEmpreinte() throws Exception {
        String numero = declarer("RANCONGICIEL", "GRAVE", null);
        byte[] pdf = "%PDF-1.7\n1 0 obj\n<<>>\nendobj\n%%EOF".getBytes(StandardCharsets.US_ASCII);
        var envoi = mvc.perform(multipart(API + "/incidents/" + numero + "/pieces-jointes")
                .file(new MockMultipartFile("fichier", "../rapport.pdf", "application/octet-stream", pdf))
                .header("Authorization", "Bearer rssi").header("Idempotency-Key", UUID.randomUUID().toString()))
                .andReturn();
        assertThat(envoi.getResponse().getStatus()).isEqualTo(201);
        JsonNode pj = json.readTree(envoi.getResponse().getContentAsString());
        assertThat(pj.get("nom").asText()).isEqualTo("rapport.pdf");
        assertThat(pj.get("sha256").asText()).isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf)));
        assertThat(pj.get("type_contenu").asText()).isEqualTo("application/pdf");

        Reponse telechargement = lire("/pieces-jointes/" + pj.get("id").asText(), "analyste");
        assertThat(telechargement.statut()).isEqualTo(200);
        assertThat(telechargement.octets()).isEqualTo(pdf);
        assertThat(telechargement.resultat.getResponse().getHeader("Content-Disposition")).contains("attachment");
        assertThat(lire("/pieces-jointes/" + pj.get("id").asText(), "rssi-fes").statut()).isEqualTo(404);
        assertThat(lire("/incidents/" + numero + "/pieces-jointes", "rssi").corps()).hasSize(1);

        assertThat(envoyer(numero, "virus.exe", "MZ...".getBytes())).isEqualTo(400);
        assertThat(envoyer(numero, "faux.pdf", "pas un pdf".getBytes())).as("signature contrôlée").isEqualTo(400);
        assertThat(envoyer(numero, "vide.txt", new byte[0])).isEqualTo(400);
        for (int k = 0; k < 9; k++) {
            assertThat(envoyer(numero, "journal-" + k + ".log", ("ligne " + k).getBytes())).isEqualTo(201);
        }
        assertThat(envoyer(numero, "onzieme.txt", "x".getBytes())).as("10 au maximum").isEqualTo(400);
    }

    private int envoyer(String numero, String nom, byte[] contenu) throws Exception {
        return mvc.perform(multipart(API + "/incidents/" + numero + "/pieces-jointes")
                        .file(new MockMultipartFile("fichier", nom, "application/octet-stream", contenu))
                        .header("Authorization", "Bearer analyste").header("Idempotency-Key", UUID.randomUUID().toString()))
                .andReturn().getResponse().getStatus();
    }
}
