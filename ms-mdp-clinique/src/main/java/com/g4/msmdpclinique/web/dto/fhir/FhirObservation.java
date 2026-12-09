package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * The subset of a FHIR R4 Observation this service reads and emits.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirObservation(
        String resourceType,
        String id,
        String status,
        List<CodeableConcept> category,
        CodeableConcept code,
        Reference subject,
        Reference encounter,
        String effectiveDateTime,
        Quantity valueQuantity,
        String valueString) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Coding(String system, String code, String display) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CodeableConcept(List<Coding> coding, String text) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Reference(String reference) {
    }

    /**
     * {@code comparator} is only read to be refused: it is not stored, and dropping
     * it would change the result.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Quantity(Number value, String comparator, String unit, String code) {
    }
}
