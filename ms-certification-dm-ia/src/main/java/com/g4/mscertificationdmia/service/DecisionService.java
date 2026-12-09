package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.config.S2Properties;
import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.Decision;
import com.g4.mscertificationdmia.domain.DecisionOutcome;
import com.g4.mscertificationdmia.domain.DossierStateException;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.domain.DossierType;
import com.g4.mscertificationdmia.domain.EvaluationStatus;
import com.g4.mscertificationdmia.domain.RegistryEntry;
import com.g4.mscertificationdmia.persistence.DecisionRepository;
import com.g4.mscertificationdmia.persistence.DossierRepository;
import com.g4.mscertificationdmia.persistence.EvaluationRepository;
import com.g4.mscertificationdmia.persistence.ReferenceGenerator;
import com.g4.mscertificationdmia.persistence.RegistryEntryRepository;
import com.g4.mscertificationdmia.security.CurrentUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Committee decision on an EVALUATED dossier (spec 4.1 step 8, 4.3 step 4, task 2.2).
 * Decisions are append-only and versioned per AI; the registry entry points to the latest one.
 */
@Service
public class DecisionService {

    public record DecisionResult(Decision decision, RegistryEntry registryEntry) {}

    private final DossierRepository dossiers;
    private final EvaluationRepository evaluations;
    private final DecisionRepository decisions;
    private final RegistryEntryRepository registry;
    private final ReferenceGenerator references;
    private final AuditService audit;
    private final Clock clock;
    private final int periodMonths;

    public DecisionService(DossierRepository dossiers, EvaluationRepository evaluations, DecisionRepository decisions,
                           RegistryEntryRepository registry, ReferenceGenerator references, AuditService audit,
                           Clock clock, S2Properties.Recertification recertification) {
        this.dossiers = dossiers;
        this.evaluations = evaluations;
        this.decisions = decisions;
        this.registry = registry;
        this.references = references;
        this.audit = audit;
        this.clock = clock;
        this.periodMonths = recertification.periodMonths();
    }

    /**
     * CERTIFIED or REJECTED, with a mandatory justification.
     * 404 unknown dossier, 409 not EVALUATED / concurrent decision, 422 no finalized evaluation.
     */
    @Transactional
    public DecisionResult decide(UUID dossierId, DecisionOutcome outcome, String justification, CurrentUser user) {
        if (outcome != DecisionOutcome.CERTIFIED && outcome != DecisionOutcome.REJECTED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "outcome must be CERTIFIED or REJECTED.");
        }
        CertificationDossier dossier = dossiers.findByIdForUpdate(dossierId).orElseThrow(DecisionService::notFound);
        if (dossier.getStatus() != DossierStatus.EVALUATED) {
            throw new DossierStateException("Only an EVALUATED dossier can be decided (current: " + dossier.getStatus() + ").");
        }
        if (evaluations.findFirstByDossierIdAndStatusOrderByFinalizedAtDesc(dossierId, EvaluationStatus.FINALIZED).isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "EVALUATION_MISSING",
                    "The committee cannot decide a dossier without a finalized evaluation.");
        }
        LocalDate today = LocalDate.now(clock);

        RegistryEntry entry = null;
        AuditAction registryAction = null;
        if (dossier.getType() == DossierType.INITIAL) {
            if (outcome == DecisionOutcome.CERTIFIED) {
                if (registry.findByAiId(dossier.getAiId()).isPresent()) {
                    throw new ApiException(HttpStatus.CONFLICT, "REGISTRY_ENTRY_EXISTS",
                            "This AI already has a registry entry; use a re-certification dossier.");
                }
                entry = registry.saveAndFlush(RegistryEntry.certify(dossier, references.nextCertificateNumber(), today,
                        periodMonths));
                registryAction = AuditAction.REGISTRY_ENTRY_CREATED;
            }
        } else {
            entry = registry.findByIdForUpdate(dossier.getRecertEntryId()).orElseThrow(DecisionService::notFound);
            if (outcome == DecisionOutcome.CERTIFIED) {
                entry.recertify(dossier, today, periodMonths);
                registryAction = AuditAction.REGISTRY_ENTRY_RECERTIFIED;
            } else {
                entry.suspend(RegistryEntry.REASON_RECERTIFICATION_FAILED);
                registryAction = AuditAction.REGISTRY_ENTRY_SUSPENDED;
            }
        }

        Decision decision = Decision.certification(dossier.getAiId(), dossierId, entry == null ? null : entry.getId(),
                outcome, justification.trim(), user.uid(), decisions.nextVersionNo(dossier.getAiId()));
        try {
            decisions.saveAndFlush(decision);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "CONCURRENT_DECISION",
                    "Another decision on this AI was recorded at the same time. Reload and retry.");
        }
        if (entry != null) entry.pointTo(decision);

        DossierStatus from = dossier.getStatus();
        dossier.transitionTo(outcome == DecisionOutcome.CERTIFIED ? DossierStatus.CERTIFIED : DossierStatus.REJECTED);

        audit.record(AuditAction.DECISION_RECORDED, "DOSSIER", dossierId, Map.of(
                "from", from.name(), "to", dossier.getStatus().name(), "decisionId", decision.getId().toString(),
                "outcome", outcome.name(), "versionNo", decision.getVersionNo()));
        if (entry != null) {
            audit.record(registryAction, "REGISTRY_ENTRY", entry.getId(), Map.of(
                    "aiId", entry.getAiId(), "certificateNumber", entry.getCertificateNumber(),
                    "status", entry.getStatus().name(), "decisionId", decision.getId().toString()));
        }
        return new DecisionResult(decision, entry);
    }

    /** Decision history of a dossier: owner (other researchers get 404), agents, committee. */
    @Transactional(readOnly = true)
    public List<Decision> history(UUID dossierId, CurrentUser user) {
        CertificationDossier dossier = dossiers.findById(dossierId).orElseThrow(DecisionService::notFound);
        user.requireOwnerOrStaff(dossier.getOwnerUid());
        return decisions.findByDossierIdOrderByVersionNoAsc(dossierId);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found.");
    }
}
