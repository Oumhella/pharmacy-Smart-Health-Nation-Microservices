package com.g4.msmdpclinique.web.dto.fhir;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FhirMedicationRequest(
        String resourceType,
        String id,
        String status,
        String intent,
        FhirTypes.CodeableConcept medicationCodeableConcept,
        FhirTypes.Reference subject,
        FhirTypes.Reference encounter,
        String authoredOn,
        FhirTypes.Reference requester,
        List<Dosage> dosageInstruction,
        DispenseRequest dispenseRequest) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Dosage(String text) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DispenseRequest(
            ValidityPeriod validityPeriod,
            Integer numberOfRepeatsAllowed,
            FhirTypes.Quantity quantity,
            FhirTypes.Quantity expectedSupplyDuration) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ValidityPeriod(String start, String end) {
    }
}
