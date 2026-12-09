package com.g4.macertsoc.securite;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** §16 : un RSSI ne voit que son établissement, un référent que son service ; hors périmètre = 404. */
class CloisonnementTest {

    private final Cloisonnement c = new Cloisonnement();

    private static UtilisateurCourant analyste() {
        return new UtilisateurCourant("salma", "2210", Set.of(RolePlateforme.ANALYSTE_CERT), List.of(), null, List.of(), false);
    }

    private static UtilisateurCourant rssi(String actif) {
        return new UtilisateurCourant("youssef", "1187", Set.of(RolePlateforme.DECLARANT_HOPITAL),
                List.of("CHU_TETOUAN", "CHU_FES"), actif, List.of(), false);
    }

    private static UtilisateurCourant referentG1() {
        return new UtilisateurCourant("karim", "2047", Set.of(RolePlateforme.AGENT_AGENCE), List.of(), null,
                List.of(new ServiceReferent("G1", "ms-identite-ins")), false);
    }

    private static void code(Runnable action, CodeErreur attendu) {
        assertThatThrownBy(action::run).isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode()).isEqualTo(attendu);
    }

    @Test
    void listeDesIncidents() {
        assertThat(c.etablissementImpose(analyste())).isEmpty();
        assertThat(c.etablissementImpose(rssi("CHU_TETOUAN"))).contains("CHU_TETOUAN");
        code(() -> c.etablissementImpose(rssi(null)), CodeErreur.FORBIDDEN);
        code(() -> c.etablissementImpose(rssi("CHU_IBN_SINA_RABAT")), CodeErreur.FORBIDDEN);
        code(() -> c.etablissementImpose(referentG1()), CodeErreur.FORBIDDEN);
        // Établissement actif sans liste d'établissements autorisés : refusé (règle G1)
        code(() -> c.etablissementImpose(new UtilisateurCourant("y", "1187", Set.of(RolePlateforme.DECLARANT_HOPITAL),
                List.of(), "CHU_TETOUAN", List.of(), false)), CodeErreur.FORBIDDEN);
    }

    @Test
    void incidentDUnAutreEtablissementEstInconnu() {
        assertThatCode(() -> c.verifierAccesIncident(analyste(), "INC-1", "CHU_FES")).doesNotThrowAnyException();
        assertThatCode(() -> c.verifierAccesIncident(rssi("CHU_TETOUAN"), "INC-1", "CHU_TETOUAN")).doesNotThrowAnyException();
        // Autorisé à CHU_FES, mais l'établissement actif est CHU_TETOUAN
        code(() -> c.verifierAccesIncident(rssi("CHU_TETOUAN"), "INC-1", "CHU_FES"), CodeErreur.INCIDENT_INCONNU);
        // Incident national (sans établissement) : invisible pour un RSSI
        code(() -> c.verifierAccesIncident(rssi("CHU_TETOUAN"), "INC-1", null), CodeErreur.INCIDENT_INCONNU);
    }

    @Test
    void recommandationHorsPerimetreEstInconnue() {
        assertThatCode(() -> c.verifierAccesRecommandation(referentG1(), "REC-1", "ms-identite-ins", null))
                .doesNotThrowAnyException();
        code(() -> c.verifierAccesRecommandation(referentG1(), "REC-1", "ms-citizen-multilingual", null),
                CodeErreur.RECOMMANDATION_INCONNUE);
        assertThatCode(() -> c.verifierAccesRecommandation(rssi("CHU_TETOUAN"), "REC-2", null, "CHU_TETOUAN"))
                .doesNotThrowAnyException();
        code(() -> c.verifierAccesRecommandation(rssi("CHU_TETOUAN"), "REC-2", null, "CHU_FES"),
                CodeErreur.RECOMMANDATION_INCONNUE);
        assertThatCode(() -> c.verifierAccesRecommandation(analyste(), "REC-3", "ms-recherche", null))
                .doesNotThrowAnyException();
    }
}
