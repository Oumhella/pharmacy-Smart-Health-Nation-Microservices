package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirComposition(
        String resourceType,
        String id,
        String status,
        FhirTypes.CodeableConcept type,
        FhirTypes.Reference subject,
        FhirTypes.Reference encounter,
        String date,
        List<FhirTypes.Reference> author,
        String title,
        List<Section> section) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Section(String title, FhirTypes.CodeableConcept code, Narrative text) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Narrative(String status, String div) {
    }
}
