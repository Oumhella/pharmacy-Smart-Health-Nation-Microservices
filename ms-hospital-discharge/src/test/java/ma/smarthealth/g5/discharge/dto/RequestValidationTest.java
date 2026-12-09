package ma.smarthealth.g5.discharge.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import ma.smarthealth.g5.discharge.dto.request.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class RequestValidationTest {
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test void encounterIsRequiredAndLengthBounded() {
        assertThat(validator.validate(new CreateDischargeRequest("ENC-001"))).isEmpty();
        for (String invalid : new String[]{null, "", "   ", "x".repeat(101)}) {
            assertThat(validator.validate(new CreateDischargeRequest(invalid))).isNotEmpty();
        }
    }

    @Test void explicitMedicalConfirmationIsRequired() {
        assertThat(validator.validate(new MedicalValidationRequest(true))).isEmpty();
        assertThat(validator.validate(new MedicalValidationRequest(false))).isNotEmpty();
        assertThat(validator.validate(new MedicalValidationRequest(null))).isNotEmpty();
    }

    @Test void draftCanBeIncompleteAndMedicationIsValidatedRecursively() {
        assertThat(validator.validate(new DischargeReportRequest(null, null, null, null, null, null, null, null))).isEmpty();
        assertThat(validator.validate(new DischargePrescriptionRequest(null, null))).isEmpty();
        var medication = new MedicationRequestDto(null, " ", null, null, null, null, null);
        assertThat(validator.validate(new DischargePrescriptionRequest(true, List.of(medication))))
                .anySatisfy(error -> assertThat(error.getPropertyPath().toString()).contains("medicationName"));
        assertThat(validator.validate(new DischargePrescriptionRequest(false, List.of()))).isEmpty();
    }
}
