package ma.smarthealth.g5.discharge.dto.response;
import ma.smarthealth.g5.discharge.domain.DischargeStepStatus;
import ma.smarthealth.g5.discharge.domain.DischargeStepType;
import java.time.Instant;
public record DischargeStepResponse(Long id, DischargeStepType stepType, DischargeStepStatus status,
        Instant completedAt, String completedBy, Instant updatedAt) {}

