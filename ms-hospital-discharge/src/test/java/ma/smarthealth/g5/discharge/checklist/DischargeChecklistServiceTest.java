package ma.smarthealth.g5.discharge.checklist;

import java.time.Instant;
import java.util.*;
import ma.smarthealth.g5.discharge.checklist.ChecklistModels.*;
import ma.smarthealth.g5.discharge.client.G4DpiClient;
import ma.smarthealth.g5.discharge.client.g4.dto.G4EncounterDto;
import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.dto.request.DischargeReportRequest;
import ma.smarthealth.g5.discharge.exception.*;
import ma.smarthealth.g5.discharge.instructions.*;
import ma.smarthealth.g5.discharge.prescription.*;
import ma.smarthealth.g5.discharge.report.*;
import ma.smarthealth.g5.discharge.repository.*;
import ma.smarthealth.g5.discharge.security.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DischargeChecklistServiceTest {
    final CurrentUserProvider users=mock(CurrentUserProvider.class);
    final DischargeWorkflowRepository workflows=mock(DischargeWorkflowRepository.class);
    final DischargeStepRepository steps=mock(DischargeStepRepository.class);
    @SuppressWarnings("unchecked") final ObjectProvider<G4DpiClient> clients=mock(ObjectProvider.class);
    @SuppressWarnings("unchecked") final ObjectProvider<ReportDraftStore> stores=mock(ObjectProvider.class);
    final G4DpiClient g4=mock(G4DpiClient.class);final ReportDraftStore store=mock(ReportDraftStore.class);
    final DischargeReportService reports=mock(DischargeReportService.class);
    final DischargePrescriptionService prescriptions=mock(DischargePrescriptionService.class);
    final DischargeInstructionsService instructions=mock(DischargeInstructionsService.class);
    final DischargeChecklistService service=new DischargeChecklistService(users,workflows,steps,clients,stores,reports,prescriptions,instructions);
    final DischargeWorkflow workflow=new DischargeWorkflow();
    final List<DischargeStep> rows=new ArrayList<>();
    @BeforeEach void init() {
        workflow.setPatientIns("ins");workflow.setEncounterId("enc");workflow.setHospitalId("hospital");workflow.setDoctorInpe("doctor");workflow.setStatus(DischargeStatus.PREPARING);
        when(users.requireDoctor()).thenReturn(new CurrentUserContext("user","doctor","hospital"));
        when(workflows.findById(1L)).thenReturn(Optional.of(workflow));when(workflows.findLockedById(1L)).thenReturn(Optional.of(workflow));
        when(steps.findAllByDischarge_Id(1L)).thenReturn(rows);when(clients.getIfAvailable()).thenReturn(g4);when(stores.getIfAvailable()).thenReturn(store);
        when(g4.getEncounterById("enc")).thenReturn(encounter("IMP","in-progress"));
        for(var t:DischargeStepType.values()){var s=new DischargeStep();s.setStepType(t);s.setStatus(DischargeStepStatus.PENDING);rows.add(s);}
    }
    G4EncounterDto encounter(String kind,String status){return new G4EncounterDto("enc","ins","hospital","doctor","service",kind,status,Instant.parse("2026-01-01T00:00:00Z"),null);}
    DischargeStep step(DischargeStepType t){return rows.stream().filter(s->s.getStepType()==t).findFirst().orElseThrow();}
    void finish(DischargeStepType t,DischargeStepStatus status){var s=step(t);s.setStatus(status);s.setCompletedAt(Instant.now());s.setCompletedBy("actor");}
    void documents(){
        when(store.find(1)).thenReturn(Optional.of(new ReportDraftStore.Draft(new DischargeReportRequest("x","x",null,null,null,null,"x","x","x"),Instant.now())));
        when(store.findPrescription(1)).thenReturn(Optional.of(new ReportDraftStore.PrescriptionDraft(new PrescriptionDraftRequest(false,List.of(),null,"justification"),Instant.now())));
        when(store.findInstructions(1)).thenReturn(Optional.of(new ReportDraftStore.InstructionsDraft(new InstructionsDraftRequest("x",null,null,null,null,"x","x",false,null,null,null,null,null,null,"x"),Instant.now())));
    }
    @Test void progressIsStatusBasedAndDecisionDoesNotBlockReadiness() {
        assertThat(service.evaluate(1).progressPercentage()).isEqualTo(0);documents();
        finish(DischargeStepType.REPORT,DischargeStepStatus.COMPLETED);assertThat(service.evaluate(1).progressPercentage()).isEqualTo(25);
        finish(DischargeStepType.PRESCRIPTION,DischargeStepStatus.NOT_APPLICABLE);assertThat(service.evaluate(1).progressPercentage()).isEqualTo(50);
        finish(DischargeStepType.INSTRUCTIONS,DischargeStepStatus.COMPLETED);var ready=service.evaluate(1);
        assertThat(ready.progressPercentage()).isEqualTo(75);assertThat(ready.readyForMedicalDecision()).isTrue();assertThat(ready.blocked()).isFalse();
        assertThat(ready.prerequisites().stream().filter(p->p.stepType()==DischargeStepType.MEDICAL_DECISION).findFirst().orElseThrow().result()).isEqualTo(Result.PENDING);
        finish(DischargeStepType.MEDICAL_DECISION,DischargeStepStatus.COMPLETED);workflow.setStatus(DischargeStatus.COMPLETED);workflow.setMedicalValidatedAt(Instant.now());
        when(g4.getEncounterById("enc")).thenReturn(encounter("IMP","finished"));assertThat(service.evaluate(1).progressPercentage()).isEqualTo(100);
        verify(workflows,never()).save(any());verify(steps,never()).save(any());
    }
    @Test void missingInconsistentAndUnavailableDocumentsBlockWithoutChangingProgress() {
        finish(DischargeStepType.REPORT,DischargeStepStatus.COMPLETED);var missing=service.evaluate(1);
        assertThat(missing.progressPercentage()).isEqualTo(25);assertThat(missing.blocked()).isTrue();assertThat(missing.blockingReasons()).anyMatch(r->r.code().equals("REQUIRED_DOCUMENT_MISSING"));
        documents();doThrow(new ApiException(HttpStatus.BAD_REQUEST,"INVALID","invalid")).when(reports).validateComplete(any());
        assertThat(service.evaluate(1).blockingReasons()).anyMatch(r->r.code().equals("DOCUMENT_INCONSISTENT"));
        reset(reports);when(store.find(1)).thenThrow(new DpiServiceUnavailableException());
        assertThat(service.evaluate(1).blockingReasons()).anyMatch(r->r.code().equals("DOCUMENT_STORAGE_UNAVAILABLE"));
    }
    @Test void pendingIsNotAnomalyAndMissingOrDuplicateStepsAre() {
        var pending=service.evaluate(1);assertThat(pending.blocked()).isFalse();assertThat(pending.readyForMedicalDecision()).isFalse();
        rows.remove(step(DischargeStepType.INSTRUCTIONS));assertThat(service.evaluate(1).blocked()).isTrue();assertThat(service.evaluate(1).progressPercentage()).isNull();
        rows.add(step(DischargeStepType.REPORT));assertThat(service.evaluate(1).blockingReasons()).anyMatch(r->r.code().equals("STEP_STRUCTURE_INVALID"));
    }
    @Test void unavailableInactiveAndNonHospitalEncounterAreDifferent() {
        when(g4.getEncounterById("enc")).thenThrow(new DpiServiceUnavailableException());assertThat(service.evaluate(1).blockingReasons()).anyMatch(r->r.code().equals("G4_UNAVAILABLE"));
        doReturn(encounter("IMP","finished")).when(g4).getEncounterById("enc");assertThat(service.evaluate(1).blockingReasons()).anyMatch(r->r.code().equals("ENCOUNTER_NOT_ACTIVE"));
        doReturn(encounter("AMB","in-progress")).when(g4).getEncounterById("enc");assertThat(service.evaluate(1).blockingReasons()).anyMatch(r->r.code().equals("ENCOUNTER_NOT_ELIGIBLE"));
    }
    @Test void unauthorizedAndMissingFailBeforeExternalReads() {
        workflow.setDoctorInpe("another");assertThatThrownBy(()->service.evaluate(1)).isInstanceOf(AccessDeniedException.class);verifyNoInteractions(g4,store);
        when(workflows.findById(1L)).thenReturn(Optional.empty());assertThatThrownBy(()->service.evaluate(1)).isInstanceOf(DischargeNotFoundException.class);
    }
}
