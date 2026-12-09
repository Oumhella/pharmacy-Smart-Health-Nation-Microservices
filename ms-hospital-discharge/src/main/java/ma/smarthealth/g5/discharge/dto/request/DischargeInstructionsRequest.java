package ma.smarthealth.g5.discharge.dto.request;
import java.time.LocalDate;
public record DischargeInstructionsRequest(String generalRecommendations, String activityRecommendations,
        String dietaryRecommendations, String warningSigns, String followUpInstructions,
        LocalDate followUpDate, String followUpDepartment) {}

