package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/** FHIR R4 Patient representation exposed by S4. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirPatient(
        String resourceType,
        String id,
        List<Identifier> identifier,
        Boolean active,
        List<HumanName> name,
        List<ContactPoint> telecom,
        String gender,
        String birthDate,
        List<Address> address) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Identifier(String use, String system, String value) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record HumanName(String family, List<String> given) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ContactPoint(String system, String value) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Address(List<String> line, String city) {
    }
}
