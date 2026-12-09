package com.g3.msrecherche.dto.projet;

import com.g3.msrecherche.entity.StatutProjet;

import java.util.List;
import java.util.Map;

/**
 * Vue d'accueil du chercheur : nombre de ses projets par statut et derniers dépôts.
 *
 * @param parStatut effectifs par statut (tous les statuts présents, éventuellement à zéro)
 * @param recents   derniers projets déposés, du plus récent au plus ancien
 */
public record StatistiquesProjetResponse(
        Map<StatutProjet, Long> parStatut,
        List<ProjetResumeResponse> recents) {
}
