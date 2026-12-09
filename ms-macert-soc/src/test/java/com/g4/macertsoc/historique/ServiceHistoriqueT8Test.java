package com.g4.macertsoc.historique;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.OrigineIncident;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.persistance.depot.IncidentDepot;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.securite.JetonsDeTest;
import com.g4.macertsoc.securite.RolePlateforme;
import com.g4.macertsoc.securite.UtilisateurCourant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * T8 : service d'historique ({@link ServiceHistorique}) : qui, quand, quoi, masquage des entrées
 * internes (M4, alertes techniques) au RSSI et respect du cloisonnement (§9.8, §16).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(JetonsDeTest.class)
@Transactional
class ServiceHistoriqueT8Test {

    @Autowired
    ServiceHistorique serviceHistorique;
    @Autowired
    IncidentDepot incidentDepot;

    private static final UtilisateurCourant RSSI_TETOUAN = new UtilisateurCourant(
            "y.idrissi@chu-tetouan.ma", "1187",
            Set.of(RolePlateforme.DECLARANT_HOPITAL),
            List.of("CHU_TETOUAN", "CHU_FES"), "CHU_TETOUAN", List.of(), false);

    private static final UtilisateurCourant RSSI_AGADIR = new UtilisateurCourant(
            "r.amrani@agadir.ma", "1199",
            Set.of(RolePlateforme.DECLARANT_HOPITAL),
            List.of("HOPITAL_HASSAN2_AGADIR"), "HOPITAL_HASSAN2_AGADIR", List.of(), false);

    private static final UtilisateurCourant ANALYSTE = new UtilisateurCourant(
            "salma.benali@macert-sante.ma", "2210",
            Set.of(RolePlateforme.ANALYSTE_CERT),
            List.of(), null, List.of(), false);

    private Incident creerIncident(String numero, String etablissementId) {
        Instant t = Instant.parse("2026-12-03T09:00:00Z");
        return incidentDepot.saveAndFlush(new Incident(
                numero, TypeIncident.COMPTE_COMPROMIS, "Compte suspect", "Détails techniques",
                Gravite.GRAVE, OrigineIncident.DECLARATION, etablissementId, "1187",
                t, t, t.plus(4, ChronoUnit.HOURS), t));
    }

    @Test
    void entreesInternesMasqueesAuRssiEtVisiblesPourAnalyste() {
        Incident inc = creerIncident("INC-2026-8001", "CHU_TETOUAN");

        serviceHistorique.enregistrerAction(inc, RSSI_TETOUAN, "Déclaration reçue");
        serviceHistorique.enregistrerAutomatique(inc, ServiceHistorique.AUTEUR_SYSTEME_S3, "Délai de qualification démarré (4 h)");
        serviceHistorique.enregistrerAutomatiqueInterne(inc, "ms-ia-fraude", "Alerte technique regroupée (140 FSE)");
        serviceHistorique.enregistrerActionInterne(inc, ANALYSTE, "Enquête M4 lancée sur le compte 1042");
        serviceHistorique.enregistrerAction(inc, ANALYSTE, "Incident qualifié « Grave »");

        List<EntreeHistorique> vueRssi = serviceHistorique.listerPour(inc, RSSI_TETOUAN);
        assertThat(vueRssi).hasSize(3)
                .extracting(EntreeHistorique::libelle)
                .containsExactly(
                        "Déclaration reçue",
                        "Délai de qualification démarré (4 h)",
                        "Incident qualifié « Grave »");
        assertThat(vueRssi).allSatisfy(e -> assertThat(e.interne()).isFalse());
        assertThat(vueRssi.get(0).auteur()).isEqualTo("1187");
        assertThat(vueRssi.get(0).automatique()).isFalse();
        assertThat(vueRssi.get(1).auteur()).isEqualTo("S3");
        assertThat(vueRssi.get(1).automatique()).isTrue();

        List<EntreeHistorique> vueAnalyste = serviceHistorique.listerPour(inc, ANALYSTE);
        assertThat(vueAnalyste).hasSize(5)
                .extracting(EntreeHistorique::libelle)
                .containsExactly(
                        "Déclaration reçue",
                        "Délai de qualification démarré (4 h)",
                        "Alerte technique regroupée (140 FSE)",
                        "Enquête M4 lancée sur le compte 1042",
                        "Incident qualifié « Grave »");
    }

    @Test
    void rssiAutreEtablissementRefuseEn404() {
        Incident inc = creerIncident("INC-2026-8002", "CHU_TETOUAN");
        serviceHistorique.enregistrerAction(inc, RSSI_TETOUAN, "Déclaration reçue");

        assertThatThrownBy(() -> serviceHistorique.listerPour(inc, RSSI_AGADIR))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(CodeErreur.INCIDENT_INCONNU);
    }

    @Test
    void validationEtTroncatureLibelle() {
        Incident inc = creerIncident("INC-2026-8003", "CHU_TETOUAN");

        assertThatThrownBy(() -> serviceHistorique.enregistrer(inc, " ", "Action", false, false))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> serviceHistorique.enregistrer(inc, "2210", " ", false, false))
                .isInstanceOf(IllegalArgumentException.class);

        String longLibelle = "A".repeat(600);
        EntreeHistorique entree = serviceHistorique.enregistrerAction(inc, ANALYSTE, longLibelle);
        assertThat(entree.libelle()).hasSize(500).endsWith("...");
    }
}

