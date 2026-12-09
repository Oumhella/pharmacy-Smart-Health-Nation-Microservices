package ma.smarthealth.g5.discharge.validation;

import java.time.Instant;
import ma.smarthealth.g5.discharge.domain.DischargeStatus;
import ma.smarthealth.g5.discharge.domain.DischargeStepStatus;

public record MedicalValidationResponse(long dischargeId, DischargeStatus status, int progressPercentage,
        Instant medicalValidatedAt, DischargeStepStatus medicalDecisionStatus, String completedBy,
        boolean localSimulation, boolean publishedToG4, String observations) {
    @Override public String toString() { return "MedicalValidationResponse[clinical content redacted]"; }
}
