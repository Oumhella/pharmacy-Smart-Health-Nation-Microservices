package com.g3.msrecherche.dto.comite;

import com.g3.msrecherche.entity.StatutProjet;

import java.time.Instant;

/**
 * Ligne de la liste des demandes affichée au comité.
 *
 * @param id             identifiant du projet
 * @param titre          titre du projet
 * @param chercheurId    identifiant INS du chercheur ("sub" du JWT)
 * @param statut         statut courant du projet
 * @param dateSoumission date de dépôt
 */
public record DemandeResumeResponse(
        Long id,
        String titre,
        String chercheurId,
        StatutProjet statut,
        Instant dateSoumission) {
}
