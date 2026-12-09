package com.g4.macertsoc.incident;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;

import java.util.Collection;

/**
 * Machine d'états d'un incident (§9.7). Seule source de vérité des transitions : chaque service métier
 * appelle {@link #verifier} avant d'agir, puis enregistre {@link #statutApres}.
 * <pre>
 * DECLARE ──► QUALIFIE ──► EN_TRAITEMENT ⇄ EN_ATTENTE_CONFIRMATION ──► CLOS
 *    └──► FAUSSE_ALERTE
 * </pre>
 * Toute autre transition est refusée : {@code 422 TRANSITION_INTERDITE} ; une clôture avec une
 * recommandation ouverte : {@code 422 RECOMMANDATIONS_NON_CONFIRMEES}.
 * Mêmes règles que {@code actionPermise} et {@code statutApresRecommandations} de la maquette.
 */
public final class MachineEtatsIncident {

    private MachineEtatsIncident() {
    }

    /**
     * Vérifie qu'une action est permise.
     *
     * @param recommandations statuts des recommandations de l'incident (utilisé pour la clôture)
     * @throws ApiException 422 si l'action est interdite dans ce statut
     */
    public static void verifier(ActionIncident action, StatutIncident statut,
                                Collection<StatutRecommandation> recommandations) {
        switch (action) {
            case ASSIGNER -> exigerNonTermine(statut);
            case QUALIFIER -> exiger(statut == StatutIncident.DECLARE,
                    "Seul un incident DECLARE peut être qualifié (statut actuel : " + statut + ").");
            case CLASSER_FAUSSE_ALERTE -> exiger(statut == StatutIncident.DECLARE,
                    "Seul un incident DECLARE peut être classé fausse alerte (statut actuel : " + statut + ").");
            case ENQUETER, RECOMMANDER -> {
                exigerNonTermine(statut);
                exiger(statut != StatutIncident.DECLARE, "Qualifiez d'abord l'incident.");
            }
            case CLOTURER -> {
                exigerNonTermine(statut);
                exiger(statut != StatutIncident.DECLARE, "Qualifiez d'abord l'incident.");
                long ouvertes = recommandations.stream().filter(StatutRecommandation::estOuverte).count();
                if (ouvertes > 0) {
                    throw new ApiException(CodeErreur.RECOMMANDATIONS_NON_CONFIRMEES, ouvertes
                            + " recommandation(s) encore A_FAIRE ou BLOQUEE : clôture impossible.");
                }
            }
        }
    }

    /** Raccourci sans recommandations, pour toutes les actions sauf la clôture. */
    public static void verifier(ActionIncident action, StatutIncident statut) {
        verifier(action, statut, java.util.List.of());
    }

    /**
     * Statut après une action réussie.
     *
     * @param recommandationsApres statuts des recommandations <b>après</b> l'action (nouvelle incluse pour RECOMMANDER)
     */
    public static StatutIncident statutApres(ActionIncident action, StatutIncident statut,
                                             Collection<StatutRecommandation> recommandationsApres) {
        return switch (action) {
            case ASSIGNER -> statut;
            case QUALIFIER -> StatutIncident.QUALIFIE;
            case CLASSER_FAUSSE_ALERTE -> StatutIncident.FAUSSE_ALERTE;
            // Première action : QUALIFIE → EN_TRAITEMENT
            case ENQUETER -> statut == StatutIncident.QUALIFIE ? StatutIncident.EN_TRAITEMENT : statut;
            // Une nouvelle recommandation ramène en traitement, puis le recalcul s'applique
            case RECOMMANDER -> statutApresRecommandations(StatutIncident.EN_TRAITEMENT, recommandationsApres);
            case CLOTURER -> StatutIncident.CLOS;
        };
    }

    /**
     * Recalcul automatique après un changement de recommandation (création, confirmation, blocage, annulation) :
     * <ul>
     *     <li>une recommandation BLOQUEE → EN_TRAITEMENT ;</li>
     *     <li>sinon au moins une A_FAIRE → EN_ATTENTE_CONFIRMATION ;</li>
     *     <li>sinon le statut ne change pas (la clôture reste une décision de l'analyste).</li>
     * </ul>
     * Sans effet sur un incident DECLARE ou terminé.
     */
    public static StatutIncident statutApresRecommandations(StatutIncident statut,
                                                            Collection<StatutRecommandation> recommandations) {
        if (statut == StatutIncident.DECLARE || statut.estTermine()) {
            return statut;
        }
        if (recommandations.contains(StatutRecommandation.BLOQUEE)) {
            return StatutIncident.EN_TRAITEMENT;
        }
        if (recommandations.contains(StatutRecommandation.A_FAIRE)) {
            return StatutIncident.EN_ATTENTE_CONFIRMATION;
        }
        return statut;
    }

    /** Pour les actions hors §9.7 qui exigent un incident non terminé (rattacher une alerte, §9.8). */
    public static void exigerNonTermine(StatutIncident statut) {
        exiger(!statut.estTermine(), "L'incident est terminé (" + statut + ") : aucune action possible.");
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new ApiException(CodeErreur.TRANSITION_INTERDITE, message);
        }
    }
}
