package ma.smarthealth.g5.discharge.dto.request;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record MedicationRequestDto(@Size(max = 255) String medicationReference,
        @NotBlank @Size(max = 255) String medicationName,
        @Size(max = 255) String dosage, @Size(max = 255) String frequency,
        @Size(max = 255) String duration, @Size(max = 255) String route,
        @Size(max = 2000) String instructions) {}

