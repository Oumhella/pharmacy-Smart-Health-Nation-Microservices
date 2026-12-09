package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirDiagnosticReport(
        String resourceType,
        String id,
        String status,
        List<FhirTypes.CodeableConcept> category,
        FhirTypes.CodeableConcept code,
        FhirTypes.Reference subject,
        FhirTypes.Reference encounter,
        String effectiveDateTime,
        List<FhirTypes.Reference> result,
        List<FhirTypes.Attachment> presentedForm) {
}
