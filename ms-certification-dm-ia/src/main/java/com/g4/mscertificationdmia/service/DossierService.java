package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditEvent;
import com.g4.mscertificationdmia.audit.AuditEventRepository;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.ComplementRequest;
import com.g4.mscertificationdmia.domain.DossierDocument;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.domain.RiskClass;
import com.g4.mscertificationdmia.integration.S1AiSystem;
import com.g4.mscertificationdmia.integration.S1Client;
import com.g4.mscertificationdmia.persistence.ComplementRequestRepository;
import com.g4.mscertificationdmia.persistence.DossierRepository;
import com.g4.mscertificationdmia.domain.DocType;
import com.g4.mscertificationdmia.domain.DossierCompleteness;
import com.g4.mscertificationdmia.persistence.DocumentRepository;
import com.g4.mscertificationdmia.persistence.DossierSpecifications;
import com.g4.mscertificationdmia.persistence.DecisionRepository;
import com.g4.mscertificationdmia.domain.Decision;
import com.g4.mscertificationdmia.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class DossierService {

    private static final Logger log = LoggerFactory.getLogger(DossierService.class);
    private static final int MAX_PAGE_SIZE = 100;

    /** A dossier with its documents, complement requests, and state timeline. */
    public record DossierDetail(CertificationDossier dossier, List<DossierDocument> documents,
                                List<ComplementRequest> complementRequests, List<AuditEvent> history,
                                List<Decision> decisions) {

        public DossierDetail(CertificationDossier dossier, List<DossierDocument> documents,
                             List<ComplementRequest> complementRequests, List<AuditEvent> history) {
            this(dossier, documents, complementRequests, history, List.of());
        }
    }

    private final S1Client s1;
    private final DossierRepository dossiers;
    private final DocumentRepository documents;
    private final ComplementRequestRepository complements;
    private final AuditEventRepository auditEvents;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final ComplementProperties complementProps;
    private final DecisionRepository decisions;

    public DossierService(S1Client s1, DossierRepository dossiers, DocumentRepository documents,
                          ComplementRequestRepository complements, AuditEventRepository auditEvents,
                          AuditService audit, TransactionTemplate tx, ComplementProperties complementProps,
                          DecisionRepository decisions) {
        this.decisions = decisions;
        this.s1 = s1;
        this.dossiers = dossiers;
        this.documents = documents;
        this.complements = complements;
        this.auditEvents = auditEvents;
        this.audit = audit;
        this.tx = tx;
        this.complementProps = complementProps;
    }

    // ---------------------------------------------------------------- open (1.7a)

    /**
     * Opens a dossier (spec 4.1 step 1). S1 is called BEFORE the transaction starts, so no database
     * connection is held while waiting for S1 (up to ~6 s with the retry).
     *
     * 404 unknown aiId, 422 AI_NOT_REGISTERED, 403 not the owner, 409 ACTIVE_DOSSIER_EXISTS, 503 S1_UNAVAILABLE.
     * The risk class never blocks: LOW, MEDIUM and HIGH AIs can all be certified.
     */
    public CertificationDossier open(String aiId, CurrentUser user, String bearerToken) {
        S1AiSystem ai = s1.get(aiId, bearerToken);

        if (!ai.isRegistered()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "AI_NOT_REGISTERED",
                    "The AI is not registered in S1.");
        }
        if (!Objects.equals(ai.ownerUid(), user.uid())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "You are not the owner of this AI.");
        }
        RiskClass riskClass = requireUsableSnapshot(ai);

        return tx.execute(status -> create(ai, riskClass, user));
    }

    private CertificationDossier create(S1AiSystem ai, RiskClass riskClass, CurrentUser user) {
        if (dossiers.existsByAiIdAndStatusNotIn(ai.aiId(), DossierStatus.terminalStatuses())) {
            throw activeDossierExists();
        }
        CertificationDossier dossier = CertificationDossier.draftFrom(ai, riskClass, user.uid());
        try {
            // flush now so the partial unique index (two simultaneous requests) fails inside this try
            dossiers.saveAndFlush(dossier);
        } catch (DataIntegrityViolationException e) {
            throw activeDossierExists();
        }
        audit.record(AuditAction.DOSSIER_OPENED, "DOSSIER", dossier.getId(),
                Map.of("aiId", ai.aiId(), "riskClass", riskClass.name(), "type", dossier.getType().name()));
        return dossier;
    }

    /** A REGISTERED AI always has a risk class and a name (spec 8.1). Anything else is an S1 contract violation. */
    private RiskClass requireUsableSnapshot(S1AiSystem ai) {
        try {
            if (ai.riskClass() == null || ai.name() == null || ai.organization() == null) {
                throw new IllegalArgumentException("missing field");
            }
            return RiskClass.valueOf(ai.riskClass());
        } catch (IllegalArgumentException e) {
            log.error("S1 returned a REGISTERED AI without a usable risk class, name or organization (aiId={})",
                    ai.aiId());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "S1_UNAVAILABLE",
                    "The AI registry (S1) returned incomplete data.");
        }
    }

    // ---------------------------------------------------------------- reads (1.7b)

    /** Owner or staff. Another researcher's dossier answers 404, so its existence is not revealed. */
    @Transactional(readOnly = true)
    public DossierDetail detail(UUID id, CurrentUser user) {
        CertificationDossier dossier = find(id);
        user.requireOwnerOrStaff(dossier.getOwnerUid());
        List<DossierDocument> activeDocs = documents.findByDossierIdAndDeletedAtIsNullOrderByUploadedAtAsc(id);
        List<ComplementRequest> complementList = complements.findByDossierIdOrderByRoundAsc(id);
        List<AuditEvent> history =
                auditEvents.findByEntityTypeAndEntityIdOrderByIdAsc("DOSSIER", id.toString());
        return new DossierDetail(dossier, activeDocs, complementList, history,
                decisions.findByDossierIdOrderByVersionNoAsc(id));
    }

    /** The researcher's own dossiers, newest first. This is the call Groupe A's dashboard uses. */
    @Transactional(readOnly = true)
    public Page<CertificationDossier> mine(CurrentUser user, int page, int size) {
        return dossiers.findByOwnerUid(user.uid(), pageable(page, size));
    }

    /** Staff queue: every dossier, with optional filters. */
    @Transactional(readOnly = true)
    public Page<CertificationDossier> list(DossierStatus status, RiskClass riskClass, String assignedTo,
                                           int page, int size) {
        return dossiers.findAll(DossierSpecifications.filter(status, riskClass, assignedTo),
                pageable(page, size));
    }

    // ---------------------------------------------------------------- transitions (1.7b)

    /** DRAFT or COMPLEMENT_REQUESTED -> SUBMITTED. Owner only. 409 wrong state, 422 incomplete. */
    @Transactional
    public CertificationDossier submit(UUID id, CurrentUser user) {
        return submit(id, null, user);
    }

    /** DRAFT or COMPLEMENT_REQUESTED -> SUBMITTED, optionally answering an open complement request. */
    @Transactional
    public CertificationDossier submit(UUID id, String answerMessage, CurrentUser user) {
        CertificationDossier dossier = findForUpdate(id);
        user.requireOwner(dossier.getOwnerUid());
        DossierStatus from = dossier.getStatus();
        from.requireTransitionTo(DossierStatus.SUBMITTED);      // 409 comes before 422

        Set<DocType> missing = DossierCompleteness.missing(dossier.getRiskClassSnapshot(),
                documents.findActiveDocTypes(id));
        if (!missing.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "DOSSIER_INCOMPLETE",
                    "Missing documents: " + missing.stream().map(Enum::name).collect(Collectors.joining(", ")) + ".");
        }

        Map<String, Object> details = new HashMap<>();
        details.put("from", from.name());
        details.put("to", DossierStatus.SUBMITTED.name());

        if (from == DossierStatus.COMPLEMENT_REQUESTED) {
            complements.findFirstByDossierIdAndAnsweredAtIsNullOrderByRoundDesc(id).ifPresent(c -> {
                c.markAnswered(Instant.now());
                details.put("complementId", c.getId().toString());
                details.put("complementRound", c.getRound());
            });
            if (answerMessage != null && !answerMessage.isBlank()) {
                details.put("message", answerMessage.trim());
            }
        }

        dossier.transitionTo(DossierStatus.SUBMITTED);
        audit.record(AuditAction.DOSSIER_SUBMITTED, "DOSSIER", dossier.getId(), details);
        return dossier;
    }

    /** Owner only. Allowed from DRAFT, SUBMITTED and COMPLEMENT_REQUESTED, otherwise 409. */
    @Transactional
    public CertificationDossier withdraw(UUID id, CurrentUser user) {
        CertificationDossier dossier = findForUpdate(id);
        user.requireOwner(dossier.getOwnerUid());
        return applyTransition(dossier, DossierStatus.WITHDRAWN, AuditAction.DOSSIER_WITHDRAWN);
    }

    // ---------------------------------------------------------------- review flow (1.9)

    /**
     * Evaluator claims a SUBMITTED dossier (SUBMITTED -> UNDER_REVIEW) and re-reads the AI from S1 (M1).
     * S1 is called outside the transaction so no DB lock is held over the network call.
     * 404 unknown dossier or AI, 409 wrong state or AI no longer REGISTERED, 503 S1_UNAVAILABLE.
     */
    public CertificationDossier claim(UUID id, CurrentUser user, String bearerToken) {
        CertificationDossier current = find(id);
        current.getStatus().requireTransitionTo(DossierStatus.UNDER_REVIEW);

        S1AiSystem ai = s1.get(current.getAiId(), bearerToken);
        if (!ai.isRegistered()) {
            throw new ApiException(HttpStatus.CONFLICT, "AI_NOT_REGISTERED",
                    "The AI is no longer registered in S1.");
        }
        RiskClass riskClass = requireUsableSnapshot(ai);

        return tx.execute(status -> {
            CertificationDossier dossier = findForUpdate(id);
            DossierStatus from = dossier.getStatus();
            dossier.claim(user.uid(), ai, riskClass);
            audit.record(AuditAction.DOSSIER_CLAIMED, "DOSSIER", dossier.getId(), Map.of(
                    "from", from.name(),
                    "to", DossierStatus.UNDER_REVIEW.name(),
                    "riskClass", riskClass.name()));
            return dossier;
        });
    }

    /**
     * Evaluator requests a complement (UNDER_REVIEW -> COMPLEMENT_REQUESTED), starting the configured deadline
     * and enforcing the maximum round limit (spec 4.5, 7.2).
     */
    @Transactional
    public ComplementRequest requestComplement(UUID id, String message, CurrentUser user) {
        CertificationDossier dossier = findForUpdate(id);
        DossierStatus from = dossier.getStatus();
        int round = dossier.requestComplement(complementProps.maxRounds());

        Instant now = Instant.now();
        Instant dueAt = now.plus(complementProps.deadlineDays(), ChronoUnit.DAYS);
        ComplementRequest complement = complements.save(
                ComplementRequest.create(id, user.uid(), message.trim(), round, now, dueAt));

        audit.record(AuditAction.COMPLEMENT_REQUESTED, "DOSSIER", dossier.getId(), Map.of(
                "from", from.name(),
                "to", DossierStatus.COMPLEMENT_REQUESTED.name(),
                "complementId", complement.getId().toString(),
                "round", round,
                "dueAt", dueAt.toString()));
        return complement;
    }

    /** Evaluator marks the dossier complete and moves it to evaluation (UNDER_REVIEW -> IN_EVALUATION). */
    @Transactional
    public CertificationDossier accept(UUID id, CurrentUser user) {
        CertificationDossier dossier = findForUpdate(id);
        DossierStatus from = dossier.getStatus();
        dossier.acceptForEvaluation();
        audit.record(AuditAction.DOSSIER_ACCEPTED, "DOSSIER", dossier.getId(),
                Map.of("from", from.name(), "to", DossierStatus.IN_EVALUATION.name()));
        return dossier;
    }

    private CertificationDossier applyTransition(CertificationDossier dossier, DossierStatus next,
                                                 AuditAction action) {
        DossierStatus from = dossier.getStatus();
        dossier.transitionTo(next);                       // throws 409 DOSSIER_STATE_INVALID
        audit.record(action, "DOSSIER", dossier.getId(), Map.of("from", from.name(), "to", next.name()));
        return dossier;
    }

    private CertificationDossier findForUpdate(UUID id) {
        return dossiers.findByIdForUpdate(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found."));
    }

    // ---------------------------------------------------------------- helpers

    private CertificationDossier find(UUID id) {
        return dossiers.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found."));
    }

    /** Spec 7.1: page is 0-based, size defaults to 20 (controller) and is capped at 100. */
    private static Pageable pageable(int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "openedAt").and(Sort.by("id")));
    }

    private static ApiException activeDossierExists() {
        return new ApiException(HttpStatus.CONFLICT, "ACTIVE_DOSSIER_EXISTS",
                "An active dossier already exists for this AI.");
    }
}
