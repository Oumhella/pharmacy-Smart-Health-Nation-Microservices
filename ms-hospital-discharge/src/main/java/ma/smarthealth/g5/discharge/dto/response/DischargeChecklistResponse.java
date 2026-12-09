package ma.smarthealth.g5.discharge.dto.response;
import java.util.List;
public record DischargeChecklistResponse(Long dischargeId, List<DischargeStepResponse> steps,
        int completedRequiredSteps, int totalRequiredSteps, boolean canValidate, List<String> blockingReasons) {}

