package com.g3.msrecherche.dto.projet;

import com.g3.msrecherche.entity.StatutProjet;

import java.time.Instant;

/** Ligne de la liste « Mes projets » d'un chercheur. */
public record ProjetResumeResponse(
        Long id,
        String titre,
        StatutProjet statut,
        Instant dateSoumission) {
}
