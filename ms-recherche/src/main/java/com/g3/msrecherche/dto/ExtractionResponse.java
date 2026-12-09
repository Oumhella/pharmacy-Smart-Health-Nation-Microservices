package com.g3.msrecherche.dto;

import java.time.Instant;
import java.util.List;

/** Contrat limité aux résultats agrégés autorisés pour un projet. */
public record ExtractionResponse(
        Long projectId,
        String status,
        Instant generatedAt,
        Integer authorizedRecordCount,
        List<CohortStatsResponse.Aggregate> aggregates,
        List<String> restrictions) {
}
