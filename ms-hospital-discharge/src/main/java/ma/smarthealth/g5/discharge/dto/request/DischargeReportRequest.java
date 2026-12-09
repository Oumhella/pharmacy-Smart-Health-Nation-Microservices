package ma.smarthealth.g5.discharge.dto.request;
import jakarta.validation.constraints.Size;
/** Incomplete drafts are accepted; completion checks the required fields. */
public record DischargeReportRequest(@Size(max=10000) String admissionReason, @Size(max=10000) String mainDiagnosis,
        @Size(max=10000) String associatedDiagnoses, @Size(max=10000) String hospitalizationSummary,
        @Size(max=10000) String examinations, @Size(max=10000) String treatments,
        @Size(max=10000) String clinicalEvolution, @Size(max=10000) String dischargeCondition,
        @Size(max=10000) String conclusion) {
    public DischargeReportRequest(String admissionReason, String mainDiagnosis, String associatedDiagnoses,
            String hospitalizationSummary, String examinations, String treatments, String clinicalEvolution,
            String dischargeCondition) {
        this(admissionReason, mainDiagnosis, associatedDiagnoses, hospitalizationSummary, examinations,
                treatments, clinicalEvolution, dischargeCondition, null);
    }
    @Override public String toString() { return "DischargeReportRequest[clinical content redacted]"; }
}

