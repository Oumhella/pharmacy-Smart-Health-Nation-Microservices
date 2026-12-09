package com.g4.macertsoc.incident;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static com.g4.macertsoc.incident.ActionIncident.ASSIGNER;
import static com.g4.macertsoc.incident.ActionIncident.CLASSER_FAUSSE_ALERTE;
import static com.g4.macertsoc.incident.ActionIncident.CLOTURER;
import static com.g4.macertsoc.incident.ActionIncident.ENQUETER;
import static com.g4.macertsoc.incident.ActionIncident.QUALIFIER;
import static com.g4.macertsoc.incident.ActionIncident.RECOMMANDER;
import static com.g4.macertsoc.incident.StatutIncident.CLOS;
import static com.g4.macertsoc.incident.StatutIncident.DECLARE;
import static com.g4.macertsoc.incident.StatutIncident.EN_ATTENTE_CONFIRMATION;
import static com.g4.macertsoc.incident.StatutIncident.EN_TRAITEMENT;
import static com.g4.macertsoc.incident.StatutIncident.FAUSSE_ALERTE;
import static com.g4.macertsoc.incident.StatutIncident.QUALIFIE;
import static com.g4.macertsoc.incident.StatutRecommandation.A_FAIRE;
import static com.g4.macertsoc.incident.StatutRecommandation.ANNULEE;
import static com.g4.macertsoc.incident.StatutRecommandation.BLOQUEE;
import static com.g4.macertsoc.incident.StatutRecommandation.CONFIRMEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** §9.7 : transitions permises et interdites, recalcul automatique après les recommandations. */
class MachineEtatsIncidentTest {

    private static void refuse(ActionIncident action, StatutIncident statut, List<StatutRecommandation> recos, CodeErreur code) {
        assertThatThrownBy(() -> MachineEtatsIncident.verifier(action, statut, recos))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getCode())
                .isEqualTo(code);
    }

    private static void permis(ActionIncident action, StatutIncident statut, List<StatutRecommandation> recos) {
        assertThatCode(() -> MachineEtatsIncident.verifier(action, statut, recos)).doesNotThrowAnyException();
    }

    @Test
    void seulUnIncidentDeclarePeutEtreQualifieOuClasseFausseAlerte() {
        permis(QUALIFIER, DECLARE, List.of());
        permis(CLASSER_FAUSSE_ALERTE, DECLARE, List.of());
        for (StatutIncident s : List.of(QUALIFIE, EN_TRAITEMENT, EN_ATTENTE_CONFIRMATION, CLOS, FAUSSE_ALERTE)) {
            refuse(QUALIFIER, s, List.of(), CodeErreur.TRANSITION_INTERDITE);
            refuse(CLASSER_FAUSSE_ALERTE, s, List.of(), CodeErreur.TRANSITION_INTERDITE);
        }
    }

    @Test
    void enqueterEtRecommanderExigentUnIncidentQualifieNonTermine() {
        for (ActionIncident a : List.of(ENQUETER, RECOMMANDER)) {
            refuse(a, DECLARE, List.of(), CodeErreur.TRANSITION_INTERDITE);
            permis(a, QUALIFIE, List.of());
            permis(a, EN_TRAITEMENT, List.of());
            permis(a, EN_ATTENTE_CONFIRMATION, List.of());
            refuse(a, CLOS, List.of(), CodeErreur.TRANSITION_INTERDITE);
            refuse(a, FAUSSE_ALERTE, List.of(), CodeErreur.TRANSITION_INTERDITE);
        }
    }

    @Test
    void clotureRefuseeTantQuUneRecommandationEstOuverte() {
        refuse(CLOTURER, EN_ATTENTE_CONFIRMATION, List.of(CONFIRMEE, A_FAIRE), CodeErreur.RECOMMANDATIONS_NON_CONFIRMEES);
        refuse(CLOTURER, EN_TRAITEMENT, List.of(BLOQUEE), CodeErreur.RECOMMANDATIONS_NON_CONFIRMEES);
        permis(CLOTURER, EN_ATTENTE_CONFIRMATION, List.of(CONFIRMEE, ANNULEE));
        permis(CLOTURER, QUALIFIE, List.of());
        refuse(CLOTURER, DECLARE, List.of(), CodeErreur.TRANSITION_INTERDITE);
        refuse(CLOTURER, CLOS, List.of(), CodeErreur.TRANSITION_INTERDITE);
    }

    @ParameterizedTest
    @EnumSource(value = StatutIncident.class, names = {"CLOS", "FAUSSE_ALERTE"})
    void unIncidentTermineNeSAssignePlus(StatutIncident termine) {
        refuse(ASSIGNER, termine, List.of(), CodeErreur.TRANSITION_INTERDITE);
    }

    @Test
    void statutsApresAction() {
        assertThat(MachineEtatsIncident.statutApres(QUALIFIER, DECLARE, List.of())).isEqualTo(QUALIFIE);
        assertThat(MachineEtatsIncident.statutApres(CLASSER_FAUSSE_ALERTE, DECLARE, List.of())).isEqualTo(FAUSSE_ALERTE);
        assertThat(MachineEtatsIncident.statutApres(ENQUETER, QUALIFIE, List.of())).isEqualTo(EN_TRAITEMENT);
        assertThat(MachineEtatsIncident.statutApres(ENQUETER, EN_ATTENTE_CONFIRMATION, List.of())).isEqualTo(EN_ATTENTE_CONFIRMATION);
        assertThat(MachineEtatsIncident.statutApres(ASSIGNER, EN_TRAITEMENT, List.of())).isEqualTo(EN_TRAITEMENT);
        assertThat(MachineEtatsIncident.statutApres(CLOTURER, EN_ATTENTE_CONFIRMATION, List.of(CONFIRMEE))).isEqualTo(CLOS);
    }

    @Test
    void nouvelleRecommandationMetEnAttenteDeConfirmation() {
        assertThat(MachineEtatsIncident.statutApres(RECOMMANDER, QUALIFIE, List.of(A_FAIRE))).isEqualTo(EN_ATTENTE_CONFIRMATION);
        // Une recommandation bloquée garde l'incident en traitement
        assertThat(MachineEtatsIncident.statutApres(RECOMMANDER, EN_ATTENTE_CONFIRMATION, List.of(A_FAIRE, BLOQUEE)))
                .isEqualTo(EN_TRAITEMENT);
    }

    @Test
    void recalculApresUneConfirmationOuUnBlocage() {
        assertThat(MachineEtatsIncident.statutApresRecommandations(EN_ATTENTE_CONFIRMATION, List.of(BLOQUEE, A_FAIRE)))
                .isEqualTo(EN_TRAITEMENT);
        assertThat(MachineEtatsIncident.statutApresRecommandations(EN_TRAITEMENT, List.of(CONFIRMEE, A_FAIRE)))
                .isEqualTo(EN_ATTENTE_CONFIRMATION);
        // Tout est confirmé : le statut ne bouge pas, la clôture reste une décision de l'analyste
        assertThat(MachineEtatsIncident.statutApresRecommandations(EN_ATTENTE_CONFIRMATION, List.of(CONFIRMEE, ANNULEE)))
                .isEqualTo(EN_ATTENTE_CONFIRMATION);
        assertThat(MachineEtatsIncident.statutApresRecommandations(DECLARE, List.of(A_FAIRE))).isEqualTo(DECLARE);
        assertThat(MachineEtatsIncident.statutApresRecommandations(CLOS, List.of(BLOQUEE))).isEqualTo(CLOS);
    }
}
