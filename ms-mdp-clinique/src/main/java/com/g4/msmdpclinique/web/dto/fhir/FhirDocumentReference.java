package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirDocumentReference(
        String resourceType,
        String id,
        String status,
        FhirTypes.CodeableConcept type,
        FhirTypes.Reference subject,
        String date,
        List<FhirTypes.Reference> author,
        String description,
        List<Content> content,
        Context context) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Content(FhirTypes.Attachment attachment) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Context(List<FhirTypes.Reference> encounter) {
    }
}
