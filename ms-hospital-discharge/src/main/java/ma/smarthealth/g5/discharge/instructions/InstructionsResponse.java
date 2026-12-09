package ma.smarthealth.g5.discharge.instructions;

import java.time.Instant;
import ma.smarthealth.g5.discharge.dto.response.DischargeContextResponse;

public record InstructionsResponse(DischargeContextResponse context, InstructionsDraftRequest content,
        boolean draftExists, boolean completed, boolean editable, Instant updatedAt) {
    @Override public String toString() { return "InstructionsResponse[clinical content redacted]"; }
}
