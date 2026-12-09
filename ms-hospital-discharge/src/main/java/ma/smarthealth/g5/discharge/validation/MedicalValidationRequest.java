package ma.smarthealth.g5.discharge.validation;

import jakarta.validation.constraints.Size;

public record MedicalValidationRequest(Boolean confirmed, @Size(max=10000) String observations) {
    @Override public String toString() { return "MedicalValidationRequest[clinical content redacted]"; }
}
