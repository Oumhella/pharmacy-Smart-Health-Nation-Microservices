package com.g3.msrecherche.dto.projet;

import com.g3.msrecherche.dto.comite.DecisionResponse;
import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.entity.StatutProjet;

import java.time.Instant;
import java.util.List;

/**
 * Détail d'un projet pour son chercheur.
 * <p>
 * {@code perimetre} : justification en texte libre ; {@code perimetreStructure} : périmètre appliqué à
 * l'entrepôt ({@code null} s'il n'est pas renseigné) ; {@code decisions} : historique du comité (vide
 * tant que le projet n'a pas été décidé).
 */
public record ProjetDetailResponse(
        Long id,
        String titre,
        String description,
        String objectif,
        String perimetre,
        PerimetreRecherche perimetreStructure,
        StatutProjet statut,
        Instant dateSoumission,
        Instant dateMiseAJour,
        List<DecisionResponse> decisions) {
}
