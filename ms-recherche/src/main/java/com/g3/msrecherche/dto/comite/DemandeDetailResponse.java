package com.g3.msrecherche.dto.comite;

import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.entity.StatutProjet;

import java.time.Instant;
import java.util.List;

/**
 * Détail d'une demande : informations nécessaires à l'évaluation par le comité,
 * avec l'historique des décisions (la plus récente en premier).
 * <p>
 * {@code perimetre} : justification en texte libre ; {@code perimetreStructure} : périmètre appliqué à l'entrepôt
 * si le comité accepte ({@code null} s'il n'est pas renseigné).
 */
public record DemandeDetailResponse(
        Long id,
        String titre,
        String description,
        String objectif,
        String perimetre,
        PerimetreRecherche perimetreStructure,
        String chercheurId,
        StatutProjet statut,
        Instant dateSoumission,
        Instant dateMiseAJour,
        List<DecisionResponse> decisions) {
}
