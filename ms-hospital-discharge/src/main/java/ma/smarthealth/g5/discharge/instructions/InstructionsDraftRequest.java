package ma.smarthealth.g5.discharge.instructions;

import java.time.LocalDate;
import jakarta.validation.constraints.Size;

public record InstructionsDraftRequest(@Size(max=10000) String generalRecommendations,
        @Size(max=10000) String activityRecommendations, @Size(max=10000) String dietaryRecommendations,
        @Size(max=10000) String homeCare, @Size(max=10000) String precautions,
        @Size(max=10000) String warningSigns, @Size(max=10000) String complicationAction,
        Boolean followUpRequired, @Size(max=1000) String followUpDepartment,
        @Size(max=1000) String followUpProvider, LocalDate followUpDate,
        @Size(max=10000) String followUpInstructions, @Size(max=10000) String followUpExaminations,
        @Size(max=10000) String additionalInstructions, @Size(max=10000) String noFollowUpJustification) {
    @Override public String toString() { return "InstructionsDraftRequest[clinical content redacted]"; }
}
