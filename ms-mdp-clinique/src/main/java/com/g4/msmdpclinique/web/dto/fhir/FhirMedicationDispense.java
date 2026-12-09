package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirMedicationDispense(
        String resourceType,
        String id,
        List<Identifier> identifier,
        String status,
        FhirTypes.CodeableConcept medicationCodeableConcept,
        FhirTypes.Reference subject,
        List<FhirTypes.Reference> authorizingPrescription,
        List<Performer> performer,
        String whenHandedOver,
        FhirTypes.Quantity quantity,
        FhirTypes.Quantity daysSupply) {

    /** The dispenser's own id of the dispensation (G2, Topic C). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Identifier(String value) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Performer(FhirTypes.Reference actor) {
    }
}
