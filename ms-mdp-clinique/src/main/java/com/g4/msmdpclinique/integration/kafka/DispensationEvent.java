package com.g4.msmdpclinique.integration.kafka;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;

import java.util.List;

/**
 * The Topic C message: the FHIR R4 {@code MedicationDispense} G2 builds (DPI_Reference.md §4.6). Only the paths
 * of the nine required values are read; everything else in the message is ignored.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DispensationEvent(
        String resourceType,
        List<Identifier> identifier,
        List<FhirTypes.Reference> authorizingPrescription,
        List<Performer> performer,
        String whenHandedOver,
        FhirTypes.Quantity quantity,
        FhirTypes.CodeableConcept medicationCodeableConcept,
        FhirTypes.Quantity daysSupply) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Identifier(String value) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Performer(FhirTypes.Reference actor, FhirTypes.Reference onBehalfOf) {
    }
}
