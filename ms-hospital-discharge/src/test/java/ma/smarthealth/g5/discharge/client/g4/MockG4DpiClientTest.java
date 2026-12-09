package ma.smarthealth.g5.discharge.client.g4;

import ma.smarthealth.g5.discharge.dto.request.*;
import ma.smarthealth.g5.discharge.exception.DpiServiceUnavailableException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

class MockG4DpiClientTest {
    private final MockG4DpiClient client = new MockG4DpiClient();
    private static final DischargeReportRequest REPORT = new DischargeReportRequest("clinical secret", null, null, null, null, null, null, null);
    private static final DischargePrescriptionRequest PRESCRIPTION = new DischargePrescriptionRequest(false, List.of());
    private static final DischargeInstructionsRequest INSTRUCTIONS = new DischargeInstructionsRequest(null, null, null, null, null, null, null);

    @Test void readsFixtureScenariosWithoutEnforcingBusinessOrAccessRules() {
        assertThat(client.getPatientByIns("TEST-INS-001").patientReference()).isEqualTo("PAT-001");
        assertThat(client.getEncounterById("ENC-001").status()).isEqualTo("in-progress");
        assertThat(client.getEncounterById("ENC-001").encounterClass()).isEqualTo("IMP");
        assertThat(client.getEncounterById("ENC-002").status()).isEqualTo("finished");
        assertThat(client.getEncounterById("ENC-003").encounterClass()).isEqualTo("AMB");
        assertThat(client.getEncounterById("ENC-004").hospitalId()).isEqualTo("HOSP-002");
        assertThat(client.getEncounterById("ENC-005").doctorInpe()).isEqualTo("TEST-INPE-002");
        assertThat(client.getClinicalSummary("ENC-001").diagnoses()).containsExactly("Diagnostic fictif");
    }

    @Test void missingResourcesAreDistinctAndNeverEchoInput() {
        assertThatThrownBy(() -> client.getPatientByIns("patient-secret"))
                .isInstanceOf(G4ResourceNotFoundException.class).hasMessageNotContaining("patient-secret")
                .satisfies(e -> assertThat(((G4ResourceNotFoundException)e).getResource()).isEqualTo(G4ResourceNotFoundException.Resource.PATIENT));
        assertThatThrownBy(() -> client.getEncounterById("encounter-secret"))
                .isInstanceOf(G4ResourceNotFoundException.class).hasMessageNotContaining("encounter-secret")
                .satisfies(e -> assertThat(((G4ResourceNotFoundException)e).getResource()).isEqualTo(G4ResourceNotFoundException.Resource.ENCOUNTER));
        assertThatThrownBy(() -> client.getDocument("ENC-001", "missing"))
                .isInstanceOf(G4ResourceNotFoundException.class)
                .satisfies(e -> assertThat(((G4ResourceNotFoundException)e).getResource()).isEqualTo(G4ResourceNotFoundException.Resource.DOCUMENT));
    }

    @Test void documentWritesAreDeterministicAndStoreOnlyReferences() {
        var report = client.saveDischargeReport("ENC-001", REPORT);
        var prescription = client.saveDischargePrescription("ENC-001", PRESCRIPTION);
        var instructions = client.saveDischargeInstructions("ENC-001", INSTRUCTIONS);
        var repeat = client.saveDischargeReport("ENC-001", REPORT);
        assertThat(report.documentId()).isEqualTo("DOC-REPORT-001");
        assertThat(prescription.documentType()).isEqualTo("DISCHARGE_PRESCRIPTION");
        assertThat(instructions.documentType()).isEqualTo("DISCHARGE_INSTRUCTIONS");
        assertThat(repeat.documentId()).isEqualTo("DOC-REPORT-004");
        assertThat(client.getDocument("ENC-001", report.documentId())).isEqualTo(report);
        assertThat(client.getDocuments("ENC-001")).containsExactly(report, prescription, instructions, repeat);
        assertThat(client.getDocuments("ENC-004")).isEmpty();
        assertThat(client.getDocuments("ENC-001").toString()).doesNotContain("clinical secret");
        client.reset();
        assertThat(client.getDocuments("ENC-001")).isEmpty();
        assertThat(client.saveDischargeReport("ENC-001", REPORT).documentId()).isEqualTo("DOC-REPORT-001");
    }

    @Test void unavailabilityIsDeterministicAndResettable() {
        client.setUnavailable(true);
        assertThatThrownBy(() -> client.getPatientByIns("TEST-INS-001")).isInstanceOf(DpiServiceUnavailableException.class);
        assertThatThrownBy(() -> client.saveDischargeReport("ENC-001", REPORT)).isInstanceOf(DpiServiceUnavailableException.class);
        client.reset();
        assertThat(client.getPatientByIns("TEST-INS-001")).isNotNull();
    }

    @ParameterizedTest @EnumSource(MockG4DpiClient.DocumentKind.class)
    void failuresAreSelectableForEveryDocumentKind(MockG4DpiClient.DocumentKind kind) {
        client.setWriteFailure(kind, true);
        assertThatThrownBy(() -> {
            switch (kind) {
                case REPORT -> client.saveDischargeReport("ENC-001", REPORT);
                case PRESCRIPTION -> client.saveDischargePrescription("ENC-001", PRESCRIPTION);
                case INSTRUCTIONS -> client.saveDischargeInstructions("ENC-001", INSTRUCTIONS);
            }
        }).isInstanceOf(G4DocumentWriteException.class).hasMessageNotContaining("clinical secret");
        assertThat(client.getDocuments("ENC-001")).isEmpty();
        client.setWriteFailure(kind, false);
    }
}
