package com.g3.msrecherche.dto.extraction;

import com.g3.msrecherche.dto.perimetre.Domaine;
import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;

import java.time.Instant;

/** Ligne de l'historique des extractions d'un projet (sans les données). */
public record ExtractionHistoriqueResponse(
        Long id,
        Long projetId,
        String chercheurId,
        Domaine domaine,
        int nbLignes,
        boolean tronquee,
        PerimetreRecherche perimetre,
        Instant dateExtraction) {
}
