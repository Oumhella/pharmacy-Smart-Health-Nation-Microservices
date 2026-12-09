package ma.smarthealth.g5.discharge.validation;

import java.time.Instant;
import java.util.Optional;
import ma.smarthealth.g5.discharge.checklist.DischargeChecklistService;
import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.exception.*;
import ma.smarthealth.g5.discharge.report.ReportDraftStore;
import ma.smarthealth.g5.discharge.repository.*;
import ma.smarthealth.g5.discharge.security.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class MedicalDischargeValidationService {
    private final CurrentUserProvider users;
    private final DischargeWorkflowRepository workflows;
    private final DischargeStepRepository steps;
    private final DischargeEventRepository events;
    private final DischargeChecklistService checklist;
    private final ObjectProvider<LocalMedicalValidation> local;
    private final ObjectProvider<ReportDraftStore> stores;
    private final TransactionTemplate transactions;
    public MedicalDischargeValidationService(CurrentUserProvider users,DischargeWorkflowRepository workflows,
            DischargeStepRepository steps,DischargeEventRepository events,DischargeChecklistService checklist,
            ObjectProvider<LocalMedicalValidation> local,ObjectProvider<ReportDraftStore> stores,PlatformTransactionManager tx) {
        this.users=users;this.workflows=workflows;this.steps=steps;this.events=events;this.checklist=checklist;
        this.local=local;this.stores=stores;this.transactions=new TransactionTemplate(tx);
    }
    private DischargeWorkflow authorized(DischargeWorkflow w,CurrentUserContext user) {
        if(!user.hospitalId().equals(w.getHospitalId()) || !user.doctorInpe().equals(w.getDoctorInpe())) throw new AccessDeniedException("Access denied.");
        return w;
    }
    private ApiException conflict(String message) { return new ApiException(HttpStatus.CONFLICT,"MEDICAL_VALIDATION_CONFLICT",message); }
    private ReportDraftStore store() { var s=stores.getIfAvailable();if(s==null || local.getIfAvailable()==null) throw new DpiServiceUnavailableException();return s; }

    public MedicalValidationResponse validate(long id, MedicalValidationRequest request) {
        var user=users.requireDoctor();
        // Verify authorization before reporting configuration or confirmation errors.
        authorized(workflows.findById(id).orElseThrow(DischargeNotFoundException::new),user);
        if(request==null || !Boolean.TRUE.equals(request.confirmed())) throw new ApiException(HttpStatus.BAD_REQUEST,"CONFIRMATION_REQUIRED","La confirmation médicale explicite est obligatoire.");
        var store=store();
        final Optional<ReportDraftStore.MedicalDecision>[] previous=new Optional[]{Optional.empty()};
        final boolean[] written={false};
        try {
            return transactions.execute(tx -> {
                var w=authorized(workflows.findLockedById(id).orElseThrow(DischargeNotFoundException::new),user);
                if(w.getStatus()!=DischargeStatus.PREPARING && w.getStatus()!=DischargeStatus.WAITING_MEDICAL_VALIDATION) throw conflict("Le dossier ne peut plus être validé médicalement.");
                if(w.getMedicalValidatedAt()!=null) throw conflict("Le dossier est déjà validé.");
                // Same transaction and same row lock as document writers; re-read the full checklist under that lock.
                var evaluated=checklist.evaluate(id);
                if(!evaluated.readyForMedicalDecision()) {
                    boolean unavailable=evaluated.blockingReasons().stream().anyMatch(r->r.code().equals("G4_UNAVAILABLE") || r.code().equals("G4_CONTEXT_UNAVAILABLE") || r.code().equals("DOCUMENT_STORAGE_UNAVAILABLE"));
                    if(unavailable) throw new DpiServiceUnavailableException();
                    throw conflict("Les prérequis médicaux ne sont pas tous satisfaits.");
                }
                var decision=steps.findByDischarge_IdAndStepType(id,DischargeStepType.MEDICAL_DECISION).orElseThrow(DischargeStepNotFoundException::new);
                if(decision.getStatus()!=DischargeStepStatus.PENDING) throw conflict("La décision médicale n'est pas en attente.");
                var now=Instant.now(); previous[0]=store.findDecision(id);
                written[0]=true;store.putDecision(id,new ReportDraftStore.MedicalDecision(request.observations(),user.userId(),now));
                if(w.getStatus()==DischargeStatus.PREPARING) {
                    DischargeStatusTransitionPolicy.requireAllowed(w.getStatus(),DischargeStatus.WAITING_MEDICAL_VALIDATION);
                    w.setStatus(DischargeStatus.WAITING_MEDICAL_VALIDATION);
                }
                DischargeStatusTransitionPolicy.requireAllowed(w.getStatus(),DischargeStatus.WAITING_DEPARTURE);
                decision.setStatus(DischargeStepStatus.COMPLETED);decision.setCompletedAt(now);decision.setCompletedBy(user.userId());steps.save(decision);
                w.setMedicalValidatedAt(now);w.setStatus(DischargeStatus.WAITING_DEPARTURE);workflows.save(w);
                var event=new DischargeEvent();event.setDischarge(w);event.setActorId(user.userId());event.setEventType("MEDICAL_VALIDATED");events.save(event);
                return new MedicalValidationResponse(id,w.getStatus(),100,now,decision.getStatus(),user.userId(),true,false,request.observations());
            });
        } catch(RuntimeException e) { if(written[0]) store.restoreDecision(id,previous[0]);throw e; }
    }

    public MedicalValidationResponse getDecision(long id) {
        var user=users.requireDoctor();var w=authorized(workflows.findById(id).orElseThrow(DischargeNotFoundException::new),user);
        var step=steps.findByDischarge_IdAndStepType(id,DischargeStepType.MEDICAL_DECISION).orElseThrow(DischargeStepNotFoundException::new);
        if(w.getMedicalValidatedAt()==null || step.getStatus()!=DischargeStepStatus.COMPLETED) throw new DischargeNotFoundException();
        var decision=store().findDecision(id).orElseThrow(DpiServiceUnavailableException::new);
        return new MedicalValidationResponse(id,w.getStatus(),100,w.getMedicalValidatedAt(),step.getStatus(),step.getCompletedBy(),true,false,decision.observations());
    }
}
