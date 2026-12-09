package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirOrganization(
        String resourceType,
        String id,
        List<Identifier> identifier,
        String name,
        List<FhirTypes.CodeableConcept> type) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Identifier(String system, String value) {
    }
}
