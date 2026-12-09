package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirAuditEvent(
        String resourceType,
        String id,
        String action,
        String recorded,
        String outcome,
        List<Agent> agent,
        Source source,
        List<Entity> entity) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Agent(
            List<FhirTypes.CodeableConcept> role,
            Who who,
            Boolean requestor,
            Network network) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Who(Identifier identifier) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Identifier(String value) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Network(String address) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Source(String site) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Entity(
            FhirTypes.Reference what,
            FhirTypes.Coding type,
            List<Detail> detail) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Detail(String type, String valueString) {
    }
}
