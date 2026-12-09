package ma.smarthealth.g5.discharge.service;

import ma.smarthealth.g5.discharge.client.g4.*;
import ma.smarthealth.g5.discharge.client.G4DpiClient;
import ma.smarthealth.g5.discharge.client.g4.dto.G4EncounterDto;
import ma.smarthealth.g5.discharge.dto.request.CreateDischargeRequest;
import ma.smarthealth.g5.discharge.exception.*;
import ma.smarthealth.g5.discharge.repository.DischargeWorkflowRepository;
import ma.smarthealth.g5.discharge.repository.DischargeStepRepository;
import ma.smarthealth.g5.discharge.mapper.DischargeStepMapper;
import ma.smarthealth.g5.discharge.mapper.DischargeWorkflowMapper;
import ma.smarthealth.g5.discharge.security.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import java.sql.SQLException;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MedicalDischargeServiceTest {
    @Mock CurrentUserProvider users;
    @Mock ObjectProvider<G4DpiClient> clients;
    @Mock G4DpiClient g4;
    @Mock DischargeWorkflowRepository workflows;
    @Mock DischargeCreationWriter writer;
    MedicalDischargeService service;
    final CurrentUserContext doctor = new CurrentUserContext("USER", "DOC", "HOSP");
    final CreateDischargeRequest request = new CreateDischargeRequest("ENC");

    @BeforeEach void setup() { service = new MedicalDischargeService(users, clients, new EncounterEligibilityPolicy(), workflows, writer,
            mock(DischargeStepRepository.class), new DischargeWorkflowMapper(), new DischargeStepMapper()); }
    G4EncounterDto encounter(String hospital, String doctor, String kind, String status, String patient) {
        return new G4EncounterDto("ENC", patient, hospital, doctor, "dept", kind, status, Instant.EPOCH, null);
    }
    void userAndG4() { when(users.requireDoctor()).thenReturn(doctor); when(clients.getIfAvailable()).thenReturn(g4); }
    void noWrites() { verifyNoInteractions(writer); }

    @Test void authorizedCreationDelegatesAfterChecks() {
        userAndG4(); var encounter = encounter("HOSP", "DOC", "IMP", "in-progress", "INS");
        when(g4.getEncounterById("ENC")).thenReturn(encounter);
        service.createDischarge(request);
        verify(workflows).existsByEncounterId("ENC"); verify(writer).create(encounter, doctor);
    }
    @Test void existingWorkflowAlwaysConflictsRegardlessOfItsStatus() {
        userAndG4(); when(g4.getEncounterById("ENC")).thenReturn(encounter("HOSP", "DOC", "IMP", "in-progress", "INS"));
        when(workflows.existsByEncounterId("ENC")).thenReturn(true);
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(DischargeAlreadyExistsException.class);
        noWrites();
    }
    @Test void absentEncounterAndUnavailableDpiCauseNoWrites() {
        userAndG4(); when(g4.getEncounterById("ENC")).thenThrow(new G4ResourceNotFoundException(G4ResourceNotFoundException.Resource.ENCOUNTER))
                .thenThrow(new DpiServiceUnavailableException());
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(G4ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(DpiServiceUnavailableException.class);
        noWrites(); verifyNoInteractions(workflows);
    }
    @Test void ineligibleEncountersAreRejected() {
        userAndG4(); when(g4.getEncounterById("ENC")).thenReturn(
                encounter("HOSP", "DOC", "IMP", "finished", "INS"),
                encounter("HOSP", "DOC", "AMB", "in-progress", "INS"));
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(DischargeValidationException.class);
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(DischargeValidationException.class);
        noWrites(); verifyNoInteractions(workflows);
    }
    @Test void crossHospitalAndOtherDoctorDeniedBeforeExistenceCheck() {
        userAndG4(); when(g4.getEncounterById("ENC")).thenReturn(
                encounter("OTHER", "DOC", "IMP", "in-progress", "INS"),
                encounter("HOSP", "OTHER", "IMP", "in-progress", "INS"));
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(AccessDeniedException.class);
        noWrites(); verifyNoInteractions(workflows);
    }
    @Test void malformedEncounterDoesNotWrite() {
        userAndG4(); when(g4.getEncounterById("ENC")).thenReturn(encounter("HOSP", "DOC", "IMP", "in-progress", null));
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(G4InvalidResponseException.class);
        noWrites(); verifyNoInteractions(workflows);
    }
    @Test void unauthenticatedOrUnauthorizedNeverCallsG4() {
        when(users.requireDoctor()).thenThrow(new InsufficientAuthenticationException("auth"), new AccessDeniedException("denied"));
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(InsufficientAuthenticationException.class);
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(clients, workflows, writer);
    }
    @Test void onlyExactMysqlUniqueViolationIsMappedAfterWriterFails() {
        userAndG4(); var encounter = encounter("HOSP", "DOC", "IMP", "in-progress", "INS");
        when(g4.getEncounterById("ENC")).thenReturn(encounter);
        RuntimeException duplicate = new RuntimeException(new SQLException("Duplicate entry 'secret' for key 'discharge_workflows.uq_discharge_encounter'", "23000", 1062));
        RuntimeException other = new RuntimeException(new SQLException("Duplicate entry 'secret' for key 'uq_discharge_step'", "23000", 1062));
        when(writer.create(encounter, doctor)).thenThrow(duplicate, other);
        assertThatThrownBy(() -> service.createDischarge(request)).isInstanceOf(DischargeAlreadyExistsException.class);
        assertThatThrownBy(() -> service.createDischarge(request)).isSameAs(other);
    }
}
