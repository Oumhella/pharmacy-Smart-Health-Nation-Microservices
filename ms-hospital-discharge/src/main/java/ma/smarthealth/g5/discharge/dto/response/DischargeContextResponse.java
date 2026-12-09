package ma.smarthealth.g5.discharge.dto.response;

import ma.smarthealth.g5.discharge.client.g4.dto.G4EncounterDto;

/** Minimal G4 context, available only after workflow access is checked. */
public record DischargeContextResponse(Patient patient, G4EncounterDto encounter) {
    public record Patient(String patientIns, String firstName, String lastName) {}
}
