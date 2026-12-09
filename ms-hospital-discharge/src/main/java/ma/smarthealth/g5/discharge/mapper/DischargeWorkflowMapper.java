package ma.smarthealth.g5.discharge.mapper;
import ma.smarthealth.g5.discharge.dto.response.DischargeResponse;
import ma.smarthealth.g5.discharge.domain.DischargeWorkflow;
import org.springframework.stereotype.Component;
import java.util.Objects;
@Component
public class DischargeWorkflowMapper {
    public DischargeResponse toResponse(DischargeWorkflow workflow) {
        Objects.requireNonNull(workflow, "workflow");
        return new DischargeResponse(workflow.getId(), workflow.getPatientIns(), workflow.getEncounterId(),
                workflow.getDoctorInpe(), workflow.getHospitalId(), workflow.getStatus(),
                UtcDates.toInstant(workflow.getMedicalValidatedAt()), UtcDates.toInstant(workflow.getCreatedAt()),
                UtcDates.toInstant(workflow.getUpdatedAt()));
    }
}
