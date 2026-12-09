package ma.smarthealth.g5.discharge.dto;

import jakarta.validation.constraints.NotBlank;

public record CreateEncounterRequest(
    @NotBlank String patientIns,
    @NotBlank String encounterClass,
    @NotBlank String doctorInpe,
    @NotBlank String motif
) {}
