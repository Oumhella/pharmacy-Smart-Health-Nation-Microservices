package com.g3.msrecherche.dto.extraction;

import com.g3.msrecherche.dto.perimetre.Domaine;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Résultat d'une extraction.
 *
 * @param colonnes noms des colonnes, dans l'ordre (contrat des vues recherche_vues)
 * @param lignes   une map colonne → valeur par ligne ; dates en ISO-8601 UTC, région en nom d'enum (FES…)
 * @param tronquee vrai si la limite de lignes a été atteinte : d'autres lignes existent
 */
public record ExtractionResponse(
        Long extractionId,
        Long projetId,
        Domaine domaine,
        List<String> colonnes,
        List<Map<String, Object>> lignes,
        int nbLignes,
        boolean tronquee,
        int limiteLignes,
        Instant dateExtraction) {
}
