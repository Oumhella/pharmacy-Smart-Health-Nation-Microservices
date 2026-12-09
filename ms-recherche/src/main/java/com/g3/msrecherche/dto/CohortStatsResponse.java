package com.g3.msrecherche.dto;

import java.time.Instant;
import java.util.List;

/** Contrat agrégé des statistiques d'une cohorte de projet. */
public record CohortStatsResponse(
        Long projectId,
        Long patientCount,
        List<RegionalCount> byRegion,
        List<Aggregate> aggregates,
        Instant updatedAt) {

    public record RegionalCount(String region, Long count) {
    }

    public record Aggregate(String label, Long value, String unit) {
    }
}
