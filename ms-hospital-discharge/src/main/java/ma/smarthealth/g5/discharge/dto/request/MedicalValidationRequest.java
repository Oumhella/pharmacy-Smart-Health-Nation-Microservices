package ma.smarthealth.g5.discharge.dto.request;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
public record MedicalValidationRequest(@NotNull @AssertTrue Boolean confirmed) {}

