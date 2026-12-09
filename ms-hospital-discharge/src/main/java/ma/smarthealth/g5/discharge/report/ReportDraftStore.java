package ma.smarthealth.g5.discharge.report;

import java.time.Instant;
import java.util.Optional;
import ma.smarthealth.g5.discharge.dto.request.DischargeReportRequest;
import ma.smarthealth.g5.discharge.prescription.PrescriptionDraftRequest;
import ma.smarthealth.g5.discharge.instructions.InstructionsDraftRequest;

/** Temporary document storage; never treats an unconfirmed G4 write as successful. */
public interface ReportDraftStore {
    record Draft(DischargeReportRequest content, Instant updatedAt) {}
    Optional<Draft> find(long workflowId);
    void put(long workflowId, Draft draft);
    void restore(long workflowId, Optional<Draft> previous);
    record PrescriptionDraft(PrescriptionDraftRequest content, Instant updatedAt) {}
    Optional<PrescriptionDraft> findPrescription(long workflowId);
    void putPrescription(long workflowId, PrescriptionDraft draft);
    void restorePrescription(long workflowId, Optional<PrescriptionDraft> previous);
    record InstructionsDraft(InstructionsDraftRequest content, Instant updatedAt) {}
    Optional<InstructionsDraft> findInstructions(long workflowId);
    void putInstructions(long workflowId, InstructionsDraft draft);
    void restoreInstructions(long workflowId, Optional<InstructionsDraft> previous);
    record MedicalDecision(String observations, String actorId, Instant validatedAt) {
        @Override public String toString() { return "MedicalDecision[clinical content redacted]"; }
    }
    Optional<MedicalDecision> findDecision(long workflowId);
    void putDecision(long workflowId, MedicalDecision decision);
    void restoreDecision(long workflowId, Optional<MedicalDecision> previous);
}
