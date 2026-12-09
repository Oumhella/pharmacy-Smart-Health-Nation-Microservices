package ma.smarthealth.g5.discharge.dto.response;
import java.util.List;
public record DischargeDetailsResponse(DischargeResponse workflow, List<DischargeStepResponse> steps,
        DischargeAdministrativeResponse administrative) {
    public DischargeDetailsResponse(DischargeResponse workflow, List<DischargeStepResponse> steps) {
        this(workflow, steps, null);
    }
}

