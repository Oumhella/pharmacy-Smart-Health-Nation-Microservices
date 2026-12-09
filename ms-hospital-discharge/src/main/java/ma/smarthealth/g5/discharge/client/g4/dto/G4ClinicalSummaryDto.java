package ma.smarthealth.g5.discharge.client.g4.dto;
import java.util.List;
/** Minimal provisional clinical data for preparation. */
public record G4ClinicalSummaryDto(String encounterId, String admissionReason, List<String> diagnoses,
        List<String> observations, List<String> examinations, List<String> treatments,
        List<String> allergies, List<String> medicalHistory) {
    public G4ClinicalSummaryDto {
        diagnoses = List.copyOf(diagnoses); observations = List.copyOf(observations);
        examinations = List.copyOf(examinations); treatments = List.copyOf(treatments);
        allergies = List.copyOf(allergies); medicalHistory = List.copyOf(medicalHistory);
    }
}

