package ma.smarthealth.g5.discharge.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.domain.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class DischargeMapperTest {
    @Test void workflowMapsOnlyPublicFieldsAndConvertsUtcDates() throws Exception {
        var workflow = new DischargeWorkflow();
        workflow.setPatientIns("TEST"); workflow.setEncounterId("ENC"); workflow.setInvoiceId("secret-invoice");
        workflow.setMedicalValidatedAt(Instant.parse("2026-12-05T12:00:00.123456Z"));
        ReflectionTestUtils.setField(workflow, "createdAt", Instant.parse("2026-12-05T12:00:00.123Z"));
        var response = new DischargeWorkflowMapper().toResponse(workflow);
        assertThat(response.status()).isEqualTo(DischargeStatus.PREPARING);
        assertThat(response.medicalValidatedAt()).isEqualTo(Instant.parse("2026-12-05T12:00:00.123Z"));
        assertThat(response.updatedAt()).isNull();
        String json = new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).writeValueAsString(response);
        assertThat(json).contains("2026-12-05T12:00:00.123Z").doesNotContain("secret-invoice", "invoiceId", "confirmedBy");
    }

    @Test void stepAndEventMapWithoutAccessingWorkflow() {
        var step = new DischargeStep(); step.setStepType(DischargeStepType.REPORT);
        step.setCompletedAt(Instant.parse("2026-01-02T03:04:05.001Z"));
        var mapper = new DischargeStepMapper();
        assertThat(mapper.toResponseList(List.of(step))).singleElement().satisfies(result -> {
            assertThat(result.stepType()).isEqualTo(DischargeStepType.REPORT);
            assertThat(result.status()).isEqualTo(DischargeStepStatus.PENDING);
            assertThat(result.completedAt()).isEqualTo(Instant.parse("2026-01-02T03:04:05.001Z"));
        });
        var event = new DischargeEvent(); event.setEventType("MEDICAL_VALIDATED"); event.setDetails("OK");
        var response = new DischargeEventMapper().toResponse(event);
        assertThat(response.eventType()).isEqualTo("MEDICAL_VALIDATED");
        assertThat(response.details()).isEqualTo("OK");
        assertThat(response.createdAt()).isNull();
    }
}
