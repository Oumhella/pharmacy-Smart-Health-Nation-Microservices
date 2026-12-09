package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirProcedure(
        String resourceType,
        String id,
        String status,
        FhirTypes.CodeableConcept code,
        FhirTypes.Reference subject,
        FhirTypes.Reference encounter,
        String performedDateTime,
        List<FhirTypes.Annotation> note) {
}
