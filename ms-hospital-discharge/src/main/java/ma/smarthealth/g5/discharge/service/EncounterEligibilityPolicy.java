package ma.smarthealth.g5.discharge.service;

import ma.smarthealth.g5.discharge.client.g4.G4InvalidResponseException;
import ma.smarthealth.g5.discharge.client.g4.dto.G4EncounterDto;
import ma.smarthealth.g5.discharge.exception.DischargeValidationException;
import ma.smarthealth.g5.discharge.security.CurrentUserContext;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/** Provisional policy until G1/G4 confirm the eligibility and delegation contracts. */
@Component
public class EncounterEligibilityPolicy {
    public void verify(G4EncounterDto encounter, String requestedId, CurrentUserContext user) {
        if (encounter == null || !valid(encounter.encounterId(), 100) || !encounter.encounterId().equals(requestedId)
                || !valid(encounter.patientIns(), 64) || !valid(encounter.hospitalId(), 64)
                || !valid(encounter.doctorInpe(), 64) || !valid(encounter.encounterClass(), 100)
                || !valid(encounter.status(), 100)) throw new G4InvalidResponseException();
        if (!user.hospitalId().equals(encounter.hospitalId()) || !user.doctorInpe().equals(encounter.doctorInpe()))
            throw new AccessDeniedException("Access denied.");
        if (!"IMP".equals(encounter.encounterClass()) || !"in-progress".equals(encounter.status()) || encounter.endDate() != null)
            throw new DischargeValidationException();
    }
    private static boolean valid(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max && value.equals(value.trim());
    }
}
