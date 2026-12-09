package ma.smarthealth.g5.discharge.prescription;

import java.util.List;
import java.util.Optional;
import ma.smarthealth.g5.discharge.client.G4DpiClient;
import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.exception.DpiServiceUnavailableException;
import ma.smarthealth.g5.discharge.report.ReportDraftStore;
import ma.smarthealth.g5.discharge.repository.*;
import ma.smarthealth.g5.discharge.security.*;
import ma.smarthealth.g5.discharge.service.MedicalDischargeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DischargePrescriptionStorageTest {
    @Test void storageFailureDoesNotCompleteOrAudit() {
        var medical=mock(MedicalDischargeService.class); var users=mock(CurrentUserProvider.class);
        var workflows=mock(DischargeWorkflowRepository.class); var steps=mock(DischargeStepRepository.class); var events=mock(DischargeEventRepository.class);
        @SuppressWarnings("unchecked") ObjectProvider<ReportDraftStore> stores=mock(ObjectProvider.class);
        @SuppressWarnings("unchecked") ObjectProvider<G4DpiClient> clients=mock(ObjectProvider.class);
        var store=mock(ReportDraftStore.class); var tx=mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus()); when(stores.getIfAvailable()).thenReturn(store);
        when(store.findPrescription(1L)).thenReturn(Optional.empty());
        when(users.requireDoctor()).thenReturn(new CurrentUserContext("actor","inpe","hospital"));
        var workflow=new DischargeWorkflow(); workflow.setDoctorInpe("inpe"); workflow.setHospitalId("hospital"); workflow.setStatus(DischargeStatus.PREPARING);
        when(workflows.findLockedById(1L)).thenReturn(Optional.of(workflow));
        var step=new DischargeStep(); step.setStatus(DischargeStepStatus.PENDING);
        when(steps.findByDischarge_IdAndStepType(1L,DischargeStepType.PRESCRIPTION)).thenReturn(Optional.of(step));
        doThrow(new DpiServiceUnavailableException()).when(store).putPrescription(eq(1L),any());
        var service=new DischargePrescriptionService(medical,users,workflows,steps,events,stores,clients,tx);
        assertThatThrownBy(()->service.save(1,new PrescriptionDraftRequest(true,List.of(),null,null))).isInstanceOf(DpiServiceUnavailableException.class);
        assertThat(step.getStatus()).isEqualTo(DischargeStepStatus.PENDING);
        verifyNoInteractions(events); verify(tx).rollback(any()); verify(store).restorePrescription(1L,Optional.empty());
    }
}
