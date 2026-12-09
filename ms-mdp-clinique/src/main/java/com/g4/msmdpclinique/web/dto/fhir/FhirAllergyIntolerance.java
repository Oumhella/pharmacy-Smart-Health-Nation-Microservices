package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirAllergyIntolerance(
        String resourceType,
        String id,
        FhirTypes.CodeableConcept clinicalStatus,
        String type,
        String criticality,
        FhirTypes.CodeableConcept code,
        FhirTypes.Reference patient,
        String recordedDate,
        List<Reaction> reaction) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Reaction(List<FhirTypes.CodeableConcept> manifestation, String severity) {
    }
}
