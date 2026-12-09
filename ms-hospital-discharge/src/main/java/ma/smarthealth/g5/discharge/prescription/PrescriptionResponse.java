package ma.smarthealth.g5.discharge.prescription;

import java.time.Instant;
import java.util.List;
import ma.smarthealth.g5.discharge.domain.DischargeStepStatus;
import ma.smarthealth.g5.discharge.dto.response.DischargeContextResponse;

public record PrescriptionResponse(DischargeContextResponse context, List<String> referenceTreatments,
        PrescriptionDraftRequest content, boolean draftExists, DischargeStepStatus status,
        boolean editable, Instant updatedAt) {
    @Override public String toString() { return "PrescriptionResponse[clinical content redacted]"; }
}
