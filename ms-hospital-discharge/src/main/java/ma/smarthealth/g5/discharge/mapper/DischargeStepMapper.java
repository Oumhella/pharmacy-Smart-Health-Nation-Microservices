package ma.smarthealth.g5.discharge.mapper;
import ma.smarthealth.g5.discharge.dto.response.DischargeStepResponse;
import ma.smarthealth.g5.discharge.domain.DischargeStep;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Objects;
@Component
public class DischargeStepMapper {
    public DischargeStepResponse toResponse(DischargeStep step) {
        Objects.requireNonNull(step, "step");
        return new DischargeStepResponse(step.getId(), step.getStepType(), step.getStatus(),
                UtcDates.toInstant(step.getCompletedAt()), step.getCompletedBy(), UtcDates.toInstant(step.getUpdatedAt()));
    }
    public List<DischargeStepResponse> toResponseList(List<DischargeStep> steps) {
        return Objects.requireNonNull(steps, "steps").stream().map(this::toResponse).toList();
    }
}
