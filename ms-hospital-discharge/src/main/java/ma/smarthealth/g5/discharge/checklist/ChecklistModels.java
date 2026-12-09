package ma.smarthealth.g5.discharge.checklist;

import java.time.Instant;
import java.util.List;
import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.dto.response.DischargeResponse;

public final class ChecklistModels {
    private ChecklistModels() {}
    public enum Result { SATISFIED, MISSING, INCONSISTENT, UNAVAILABLE, PENDING }
    public record Reason(String code, String message, String stepType, boolean anomaly) {}
    public record Prerequisite(DischargeStepType stepType, String label, DischargeStepStatus stepStatus,
            Result result, boolean satisfied, String reason, boolean editable, Boolean draftExists) {}
    public record Checklist(long dischargeId, DischargeStatus workflowStatus, Integer progressPercentage,
            int totalSteps, int satisfiedSteps, boolean readyForMedicalDecision, boolean blocked,
            List<Prerequisite> prerequisites, List<Reason> blockingReasons, Instant checkedAt) {}
    public record Summary(Integer progressPercentage, int satisfiedSteps, List<String> missingSteps,
            Boolean blocked, boolean verificationComplete) {}
    public record ListItem(DischargeResponse workflow, Summary summary) {}
}
