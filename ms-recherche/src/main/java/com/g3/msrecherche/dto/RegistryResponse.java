package com.g3.msrecherche.dto;

import java.util.List;

/** Contrat de consultation d'un registre de pathologie agrégé. */
public record RegistryResponse(
        String pathologie,
        String libelle,
        String description,
        List<CohortStatsResponse.Aggregate> indicators) {
}
