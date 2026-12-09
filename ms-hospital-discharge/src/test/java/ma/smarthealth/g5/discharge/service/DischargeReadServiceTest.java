package ma.smarthealth.g5.discharge.service;

import ma.smarthealth.g5.discharge.client.g4.*;
import ma.smarthealth.g5.discharge.client.G4DpiClient;
import ma.smarthealth.g5.discharge.client.g4.dto.*;
import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.exception.*;
import ma.smarthealth.g5.discharge.mapper.*;
import ma.smarthealth.g5.discharge.repository.*;
import ma.smarthealth.g5.discharge.security.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.*;
import org.springframework.security.access.AccessDeniedException;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DischargeReadServiceTest {
    final CurrentUserProvider users = mock(CurrentUserProvider.class);
    @SuppressWarnings("unchecked") final ObjectProvider<G4DpiClient> clients = mock(ObjectProvider.class);
    final G4DpiClient g4 = mock(G4DpiClient.class);
    final DischargeWorkflowRepository workflows = mock(DischargeWorkflowRepository.class);
    final DischargeStepRepository steps = mock(DischargeStepRepository.class);
    final DischargeCreationWriter writer = mock(DischargeCreationWriter.class);
    final MedicalDischargeService service = new MedicalDischargeService(users, clients, new EncounterEligibilityPolicy(), workflows,
            writer, steps, new DischargeWorkflowMapper(), new DischargeStepMapper());
    final CurrentUserContext doctor = new CurrentUserContext("user", "doc", "hospital");
    final DischargeWorkflow workflow = new DischargeWorkflow();
    @BeforeEach void setup() {
        when(users.requireDoctor()).thenReturn(doctor);
        workflow.setEncounterId("enc"); workflow.setPatientIns("ins"); workflow.setDoctorInpe("doc"); workflow.setHospitalId("hospital");
    }
    @Test void authorizedDetailsReturnSteps() {
        when(workflows.findById(1L)).thenReturn(Optional.of(workflow));
        var s = new DischargeStep(); s.setStepType(ma.smarthealth.g5.discharge.domain.DischargeStepType.REPORT);
        when(steps.findAllByDischarge_Id(1L)).thenReturn(List.of(s));
        assertThat(service.getDischarge(1).steps()).hasSize(1);
    }
    @Test void missingAndForbiddenDoNotReadStepsOrDpi() {
        when(workflows.findById(1L)).thenReturn(Optional.empty(), Optional.of(workflow), Optional.of(workflow));
        assertThatThrownBy(() -> service.getDischarge(1)).isInstanceOf(DischargeNotFoundException.class);
        workflow.setDoctorInpe("other");
        assertThatThrownBy(() -> service.getDischarge(1)).isInstanceOf(AccessDeniedException.class);
        workflow.setDoctorInpe("doc"); workflow.setHospitalId("other");
        assertThatThrownBy(() -> service.getDischargeContext(1)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(steps, clients, g4);
    }
    @Test void contextRequiresSameG4EncounterBeforePatientRead() {
        when(workflows.findById(1L)).thenReturn(Optional.of(workflow));
        when(clients.getIfAvailable()).thenReturn(g4);
        when(g4.getEncounterById("enc")).thenReturn(new G4EncounterDto("enc", "ins", "hospital", "doc", "dept", "IMP", "in-progress", Instant.EPOCH, null));
        when(g4.getPatientByIns("ins")).thenReturn(new G4PatientDto("ins", "pat", "A", "B", LocalDate.of(1990,1,1), "female"));
        assertThat(service.getDischargeContext(1).patient().patientIns()).isEqualTo("ins");
        when(g4.getEncounterById("enc")).thenReturn(new G4EncounterDto("enc", "ins", "other", "doc", null, "IMP", "in-progress", null, null));
        assertThatThrownBy(() -> service.getDischargeContext(1)).isInstanceOf(AccessDeniedException.class);
        verify(g4, times(1)).getPatientByIns("ins");
    }
    @Test void missingDpiFailsAndMyListIsScopedAndBounded() {
        when(workflows.findById(1L)).thenReturn(Optional.of(workflow));
        assertThatThrownBy(() -> service.getDischargeContext(1)).isInstanceOf(DpiServiceUnavailableException.class);
        when(workflows.findByDoctorInpeAndHospitalId(eq("doc"), eq("hospital"), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(workflow)));
        assertThat(service.getMyDischarges(0, 20).getContent()).hasSize(1);
        assertThatThrownBy(() -> service.getMyDischarges(0, 101)).isInstanceOf(IllegalArgumentException.class);
    }
}
