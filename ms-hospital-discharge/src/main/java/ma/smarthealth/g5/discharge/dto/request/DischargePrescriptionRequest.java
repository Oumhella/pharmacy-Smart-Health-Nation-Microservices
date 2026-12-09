package ma.smarthealth.g5.discharge.dto.request;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
public record DischargePrescriptionRequest(Boolean prescriptionRequired,
        @Valid List<@NotNull @Valid MedicationRequestDto> medications) {}

