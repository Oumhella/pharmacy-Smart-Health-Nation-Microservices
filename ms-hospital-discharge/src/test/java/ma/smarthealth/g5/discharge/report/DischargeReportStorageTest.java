package ma.smarthealth.g5.discharge.report;

import ma.smarthealth.g5.discharge.domain.DischargeWorkflow;
import ma.smarthealth.g5.discharge.exception.DpiServiceUnavailableException;
import ma.smarthealth.g5.discharge.repository.*;
import ma.smarthealth.g5.discharge.security.CurrentUserProvider;
import ma.smarthealth.g5.discharge.service.MedicalDischargeService;
import ma.smarthealth.g5.discharge.client.G4DpiClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class DischargeReportStorageTest {
    @Test void unavailableStorageFailsClosed() {
        var medical = mock(MedicalDischargeService.class);
        var workflows = mock(DischargeWorkflowRepository.class);
        @SuppressWarnings("unchecked") ObjectProvider<ReportDraftStore> stores = mock(ObjectProvider.class);
        @SuppressWarnings("unchecked") ObjectProvider<G4DpiClient> clients = mock(ObjectProvider.class);
        when(workflows.findById(1L)).thenReturn(Optional.of(new DischargeWorkflow()));
        var service = new DischargeReportService(medical, mock(CurrentUserProvider.class), workflows,
                mock(DischargeStepRepository.class), mock(DischargeEventRepository.class), stores, clients,
                mock(PlatformTransactionManager.class));
        assertThatThrownBy(() -> service.get(1)).isInstanceOf(DpiServiceUnavailableException.class);
        verifyNoInteractions(clients);
    }
}
