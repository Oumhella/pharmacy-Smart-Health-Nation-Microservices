package ma.smarthealth.g5.discharge.service;

import ma.smarthealth.g5.discharge.client.g4.dto.G4EncounterDto;
import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.mapper.*;
import ma.smarthealth.g5.discharge.repository.*;
import ma.smarthealth.g5.discharge.security.CurrentUserContext;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DischargeCreationWriterTest {
    @Mock DischargeWorkflowRepository workflows; @Mock DischargeStepRepository steps; @Mock DischargeEventRepository events;
    DischargeCreationWriter writer;
    final G4EncounterDto encounter = new G4EncounterDto("ENC", "INS", "HOSP", "DOC", "dept", "IMP", "in-progress", null, null);
    final CurrentUserContext user = new CurrentUserContext("USER", "DOC", "HOSP");
    @BeforeEach void setup() { writer = new DischargeCreationWriter(workflows, steps, events, new DischargeWorkflowMapper(), new DischargeStepMapper()); }
    void workflowSaved() { when(workflows.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0)); }

    @Test void createsWorkflowFourStepsAndAuditEvent() throws Exception {
        workflowSaved(); when(steps.saveAllAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        var response = writer.create(encounter, user);
        ArgumentCaptor<DischargeWorkflow> workflow = ArgumentCaptor.forClass(DischargeWorkflow.class);
        verify(workflows).saveAndFlush(workflow.capture());
        assertThat(workflow.getValue().getPatientIns()).isEqualTo("INS");
        assertThat(workflow.getValue().getDoctorInpe()).isEqualTo("DOC");
        assertThat(workflow.getValue().getStatus()).isEqualTo(DischargeStatus.PREPARING);
        assertThat(workflow.getValue().getInvoiceStatus()).isEqualTo(InvoiceStatus.NOT_CREATED);
        assertThat(response.steps()).hasSize(4).extracting(x -> x.stepType()).containsExactlyInAnyOrder(DischargeStepType.values());
        assertThat(response.steps()).allSatisfy(step -> { assertThat(step.status()).isEqualTo(DischargeStepStatus.PENDING); assertThat(step.completedAt()).isNull(); });
        ArgumentCaptor<DischargeEvent> event = ArgumentCaptor.forClass(DischargeEvent.class);
        verify(events).saveAndFlush(event.capture());
        assertThat(event.getValue().getDischarge()).isSameAs(workflow.getValue());
        assertThat(event.getValue().getEventType()).isEqualTo("WORKFLOW_CREATED");
        assertThat(event.getValue().getActorId()).isEqualTo("USER");
        assertThat(event.getValue().getDetails()).isNull();
        assertThat(DischargeCreationWriter.class.getMethod("create", G4EncounterDto.class, CurrentUserContext.class).getAnnotation(Transactional.class)).isNotNull();
    }
    @Test void workflowFailurePropagates() {
        when(workflows.saveAndFlush(any())).thenThrow(new IllegalStateException());
        assertThatThrownBy(() -> writer.create(encounter, user)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(steps, events);
    }
    @Test void stepFailurePropagates() {
        workflowSaved(); when(steps.saveAllAndFlush(any())).thenThrow(new IllegalStateException());
        assertThatThrownBy(() -> writer.create(encounter, user)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(events);
    }
    @Test void eventFailurePropagates() {
        workflowSaved(); when(steps.saveAllAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(events.saveAndFlush(any())).thenThrow(new IllegalStateException());
        assertThatThrownBy(() -> writer.create(encounter, user)).isInstanceOf(IllegalStateException.class);
    }
}
