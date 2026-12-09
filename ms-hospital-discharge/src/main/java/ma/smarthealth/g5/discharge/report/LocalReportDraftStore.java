package ma.smarthealth.g5.discharge.report;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("local & !mysql & !prod & !production")
public class LocalReportDraftStore implements ReportDraftStore {
    private final ConcurrentHashMap<Long, Draft> drafts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, PrescriptionDraft> prescriptions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, InstructionsDraft> instructions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, MedicalDecision> decisions = new ConcurrentHashMap<>();
    public Optional<Draft> find(long id) { return Optional.ofNullable(drafts.get(id)); }
    public void put(long id, Draft draft) { drafts.put(id, draft); }
    public void restore(long id, Optional<Draft> previous) { if (previous.isPresent()) drafts.put(id, previous.get()); else drafts.remove(id); }
    public Optional<PrescriptionDraft> findPrescription(long id) { return Optional.ofNullable(prescriptions.get(id)); }
    public void putPrescription(long id, PrescriptionDraft draft) { prescriptions.put(id, draft); }
    public void restorePrescription(long id, Optional<PrescriptionDraft> previous) { if (previous.isPresent()) prescriptions.put(id, previous.get()); else prescriptions.remove(id); }
    public Optional<InstructionsDraft> findInstructions(long id) { return Optional.ofNullable(instructions.get(id)); }
    public void putInstructions(long id, InstructionsDraft draft) { instructions.put(id, draft); }
    public void restoreInstructions(long id, Optional<InstructionsDraft> previous) { if (previous.isPresent()) instructions.put(id, previous.get()); else instructions.remove(id); }
    public Optional<MedicalDecision> findDecision(long id) { return Optional.ofNullable(decisions.get(id)); }
    public void putDecision(long id, MedicalDecision decision) { decisions.put(id,decision); }
    public void restoreDecision(long id, Optional<MedicalDecision> previous) { if(previous.isPresent()) decisions.put(id,previous.get()); else decisions.remove(id); }
}
