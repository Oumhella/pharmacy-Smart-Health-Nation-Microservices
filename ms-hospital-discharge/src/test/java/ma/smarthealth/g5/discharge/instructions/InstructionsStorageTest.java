package ma.smarthealth.g5.discharge.instructions;

import java.util.Optional;
import ma.smarthealth.g5.discharge.client.g4.dto.G4EncounterDto;
import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.dto.response.DischargeContextResponse;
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

class InstructionsStorageTest {
    @Test void missingStorageFailsClosed() {
        var medical=mock(MedicalDischargeService.class);var workflows=mock(DischargeWorkflowRepository.class);
        @SuppressWarnings("unchecked") ObjectProvider<ReportDraftStore> stores=mock(ObjectProvider.class);
        when(workflows.findById(1L)).thenReturn(Optional.of(new DischargeWorkflow()));
        var service=new DischargeInstructionsService(medical,mock(CurrentUserProvider.class),workflows,
                mock(DischargeStepRepository.class),mock(DischargeEventRepository.class),stores,mock(PlatformTransactionManager.class));
        assertThatThrownBy(()->service.get(1)).isInstanceOf(DpiServiceUnavailableException.class);
    }
    @Test void failedWriteRollsBackAndDoesNotComplete() {
        var medical=mock(MedicalDischargeService.class);var users=mock(CurrentUserProvider.class);
        var workflows=mock(DischargeWorkflowRepository.class);var steps=mock(DischargeStepRepository.class);var events=mock(DischargeEventRepository.class);
        @SuppressWarnings("unchecked") ObjectProvider<ReportDraftStore> stores=mock(ObjectProvider.class);
        var store=mock(ReportDraftStore.class);var tx=mock(PlatformTransactionManager.class);
        when(tx.getTransaction(any())).thenReturn(new SimpleTransactionStatus());when(stores.getIfAvailable()).thenReturn(store);
        when(store.findInstructions(1L)).thenReturn(Optional.empty());when(users.requireDoctor()).thenReturn(new CurrentUserContext("actor","inpe","hospital"));
        when(medical.getDischargeContext(1L)).thenReturn(new DischargeContextResponse(null,new G4EncounterDto("enc","ins","hospital","inpe",null,"IMP","in-progress",null,null)));
        var w=new DischargeWorkflow();w.setDoctorInpe("inpe");w.setHospitalId("hospital");w.setStatus(DischargeStatus.PREPARING);when(workflows.findLockedById(1L)).thenReturn(Optional.of(w));
        var step=new DischargeStep();step.setStatus(DischargeStepStatus.PENDING);when(steps.findByDischarge_IdAndStepType(1L,DischargeStepType.INSTRUCTIONS)).thenReturn(Optional.of(step));
        doThrow(new DpiServiceUnavailableException()).when(store).putInstructions(eq(1L),any());
        var service=new DischargeInstructionsService(medical,users,workflows,steps,events,stores,tx);
        var input=new InstructionsDraftRequest(null,null,null,null,null,null,null,null,null,null,null,null,null,null,null);
        assertThatThrownBy(()->service.save(1,input)).isInstanceOf(DpiServiceUnavailableException.class);
        assertThat(step.getStatus()).isEqualTo(DischargeStepStatus.PENDING);verifyNoInteractions(events);verify(tx).rollback(any());verify(store).restoreInstructions(1L,Optional.empty());
    }
}
