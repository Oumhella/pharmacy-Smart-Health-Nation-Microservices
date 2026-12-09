package ma.smarthealth.g5.discharge.prescription;

import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public record PrescriptionDraftRequest(Boolean prescriptionRequired,
        @Size(max=100) List<@NotNull @Valid Medication> medications,
        @Size(max=4000) String generalInstructions, @Size(max=4000) String justification) {
    public record Medication(@Size(max=64) String id, @Size(max=255) String medicationName,
            @Size(max=255) String medicationCode, @Size(max=255) String dosage,
            @Size(max=255) String pharmaceuticalForm, @Size(max=255) String dose,
            @Size(max=255) String frequency, @Size(max=255) String route,
            @Size(max=255) String duration, @Size(max=255) String quantity,
            @Size(max=2000) String instructions) {
        @Override public String toString() { return "Medication[clinical content redacted]"; }
    }
    @Override public String toString() { return "PrescriptionDraftRequest[clinical content redacted]"; }
}
