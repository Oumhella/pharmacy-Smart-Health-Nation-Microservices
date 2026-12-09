package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirCondition(
        String resourceType,
        String id,
        List<FhirTypes.CodeableConcept> category,
        FhirTypes.CodeableConcept clinicalStatus,
        FhirTypes.CodeableConcept code,
        FhirTypes.Reference subject,
        FhirTypes.Reference encounter,
        String onsetDateTime) {
}
