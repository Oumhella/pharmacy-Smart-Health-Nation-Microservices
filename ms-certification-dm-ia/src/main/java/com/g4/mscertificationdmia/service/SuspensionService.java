package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.domain.Decision;
import com.g4.mscertificationdmia.domain.DecisionOutcome;
import com.g4.mscertificationdmia.domain.RegistryEntry;
import com.g4.mscertificationdmia.domain.RegistryStatus;
import com.g4.mscertificationdmia.domain.S3Decision;
import com.g4.mscertificationdmia.domain.S3DecisionOutbox;
import com.g4.mscertificationdmia.domain.SuspensionCase;
import com.g4.mscertificationdmia.domain.SuspensionStatus;
import com.g4.mscertificationdmia.outbox.S3DecisionOutboxService;
import com.g4.mscertificationdmia.persistence.DecisionRepository;
import com.g4.mscertificationdmia.persistence.ReferenceGenerator;
import com.g4.mscertificationdmia.persistence.RegistryEntryRepository;
import com.g4.mscertificationdmia.persistence.S3DecisionOutboxRepository;
import com.g4.mscertificationdmia.persistence.SuspensionCaseRepository;
import com.g4.mscertificationdmia.security.CurrentUser;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Suspension after a serious incident (spec 4.4) with the M2 contract implemented by S3 (contract v2.3 §10.2):
 * S3 posts the incident, S2 answers 202 {reference_s2} at once, the committee reviews later, and every decision is
 * sent back to S3 through the outbox (EN_EXAMEN on reception, then SUSPENDU or MAINTENU).
 */
@Service
public class SuspensionService {

    /** referenceS2 to return; created = false for a replay. */
    public record Receipt(String referenceS2, boolean created) {}

    public record CaseView(SuspensionCase suspensionCase, RegistryEntry entry, List<S3DecisionOutbox> deliveries) {}

    private final SuspensionCaseRepository cases;
    private final RegistryEntryRepository registry;
    private final DecisionRepository decisions;
    private final S3DecisionOutboxRepository outboxRows;
    private final S3DecisionOutboxService outbox;
    private final ReferenceGenerator references;
    private final AuditService audit;
    private final TransactionTemplate tx;

    public SuspensionService(SuspensionCaseRepository cases, RegistryEntryRepository registry,
                             DecisionRepository decisions, S3DecisionOutboxRepository outboxRows,
                             S3DecisionOutboxService outbox, ReferenceGenerator references, AuditService audit,
                             TransactionTemplate tx) {
        this.cases = cases;
        this.registry = registry;
        this.decisions = decisions;
        this.outboxRows = outboxRows;
        this.outbox = outbox;
        this.references = references;
        this.audit = audit;
        this.tx = tx;
    }

    // ---------------------------------------------------------------- M2

    /**
     * Idempotent on (calling service, Idempotency-Key): same key + same payload = same reference_s2, nothing created;
     * same key + different payload = 409 CONFLIT_IDEMPOTENCE. A known incident_id sent with another key returns the
     * existing case. No outgoing call here: the answer stays well under the 2 s required by S3.
     * 400 certificat_id does not match the AI, 422 AUCUNE_CERTIFICATION_ACTIVE (AI not in the registry).
     */
    public Receipt receive(SuspensionCase.Incident incident, String idempotencyKey, String caller) {
        String hash = payloadHash(incident);
        Receipt replay = tx.execute(s -> replay(incident, idempotencyKey, caller, hash));
        if (replay != null) return replay;
        try {
            return tx.execute(s -> create(incident, idempotencyKey, caller, hash));
        } catch (DataIntegrityViolationException race) {
            // two identical deliveries at the same time: the unique constraints chose the winner
            Receipt winner = tx.execute(s -> replay(incident, idempotencyKey, caller, hash));
            if (winner != null) return winner;
            throw race;
        }
    }

    private Receipt replay(SuspensionCase.Incident incident, String key, String caller, String hash) {
        var byKey = cases.findByReceivedFromAndIdempotencyKey(caller, key);
        if (byKey.isPresent()) {
            if (!byKey.get().getPayloadHash().equals(hash)) {
                throw new ApiException(HttpStatus.CONFLICT, "CONFLIT_IDEMPOTENCE",
                        "This Idempotency-Key was already used with a different payload.");
            }
            return new Receipt(byKey.get().getReferenceS2(), false);
        }
        return cases.findByIncidentId(incident.incidentId())
                .map(c -> new Receipt(c.getReferenceS2(), false))
                .orElse(null);
    }

    private Receipt create(SuspensionCase.Incident incident, String key, String caller, String hash) {
        RegistryEntry entry = registry.findByAiIdForUpdate(incident.aiId()).orElseThrow(() ->
                new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "AUCUNE_CERTIFICATION_ACTIVE",
                        "This AI has no certification in the S2 registry."));
        if (incident.certificateId() != null && !incident.certificateId().equals(entry.getCertificateNumber())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    "certificat_id does not match the certificate of this AI.");
        }
        SuspensionCase c = SuspensionCase.open(incident, entry, references.nextSuspensionReference(), key, hash, caller);
        boolean alreadySuspended = entry.getStatus() == RegistryStatus.SUSPENDED;
        if (alreadySuspended) c.markAlreadySuspended(entry.getLastDecisionId());
        cases.saveAndFlush(c);

        audit.record(AuditAction.SUSPENSION_CASE_OPENED, "SUSPENSION_CASE", c.getId(), Map.of(
                "incidentId", incident.incidentId(), "aiId", incident.aiId(), "severity", incident.severity(),
                "caller", caller, "referenceS2", c.getReferenceS2(), "alreadySuspended", alreadySuspended));
        outbox.enqueue(c, entry, alreadySuspended ? S3Decision.SUSPENDU : S3Decision.EN_EXAMEN,
                alreadySuspended ? "Certification déjà suspendue" : "Dossier transmis au comité de certification",
                Instant.now());
        return new Receipt(c.getReferenceS2(), true);
    }

    // ---------------------------------------------------------------- committee

    @Transactional(readOnly = true)
    public Page<SuspensionCase> list(SuspensionStatus status, int page, int size) {
        var pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100),
                Sort.by(Sort.Direction.DESC, "receivedAt"));
        return status == null ? cases.findAll(pageable) : cases.findByStatus(status, pageable);
    }

    @Transactional(readOnly = true)
    public CaseView get(UUID caseId) {
        SuspensionCase c = cases.findById(caseId).orElseThrow(SuspensionService::notFound);
        return new CaseView(c, registry.findById(c.getRegistryEntryId()).orElseThrow(SuspensionService::notFound),
                outboxRows.findBySuspensionCaseIdOrderByCreatedAtAsc(caseId));
    }

    /**
     * CONFIRMED: the entry becomes SUSPENDED (registry updated), decision SUSPENSION_REVIEW/SUSPENDED.
     * MAINTAINED: nothing changes but the recorded decision. Both are sent to S3. 409 if the case is not OPEN.
     */
    @Transactional
    public CaseView resolve(UUID caseId, SuspensionStatus outcome, String justification, CurrentUser user) {
        if (outcome != SuspensionStatus.CONFIRMED && outcome != SuspensionStatus.MAINTAINED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "outcome must be CONFIRMED or MAINTAINED.");
        }
        SuspensionCase c = cases.findByIdForUpdate(caseId).orElseThrow(SuspensionService::notFound);
        if (c.getStatus() != SuspensionStatus.OPEN) {
            throw new ApiException(HttpStatus.CONFLICT, "SUSPENSION_CASE_CLOSED",
                    "This suspension case is already resolved (" + c.getStatus() + ").");
        }
        RegistryEntry entry = registry.findByIdForUpdate(c.getRegistryEntryId()).orElseThrow(SuspensionService::notFound);
        boolean confirm = outcome == SuspensionStatus.CONFIRMED;

        Decision decision = Decision.suspensionReview(entry.getAiId(), entry.getId(),
                confirm ? DecisionOutcome.SUSPENDED : DecisionOutcome.MAINTAINED, justification.trim(), user.uid(),
                decisions.nextVersionNo(entry.getAiId()));
        try {
            decisions.saveAndFlush(decision);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "CONCURRENT_DECISION",
                    "Another decision on this AI was recorded at the same time. Reload and retry.");
        }
        if (confirm) entry.suspend(RegistryEntry.REASON_INCIDENT);
        entry.pointTo(decision);
        c.resolve(outcome, decision, user.uid());

        audit.record(AuditAction.SUSPENSION_RESOLVED, "SUSPENSION_CASE", c.getId(), Map.of(
                "outcome", outcome.name(), "decisionId", decision.getId().toString(),
                "incidentId", c.getIncidentId(), "versionNo", decision.getVersionNo()));
        if (confirm) {
            audit.record(AuditAction.REGISTRY_ENTRY_SUSPENDED, "REGISTRY_ENTRY", entry.getId(), Map.of(
                    "aiId", entry.getAiId(), "reason", RegistryEntry.REASON_INCIDENT,
                    "incidentId", c.getIncidentId()));
        }
        outbox.enqueue(c, entry, confirm ? S3Decision.SUSPENDU : S3Decision.MAINTENU, justification.trim(),
                decision.getDecidedAt());
        return new CaseView(c, entry, outboxRows.findBySuspensionCaseIdOrderByCreatedAtAsc(caseId));
    }

    /** Relaunches the deliveries of this case that ended in ECHEC. Returns how many were requeued. */
    @Transactional
    public int requeueFailedDeliveries(UUID caseId) {
        SuspensionCase c = cases.findById(caseId).orElseThrow(SuspensionService::notFound);
        int count = 0;
        for (S3DecisionOutbox row : outboxRows.findBySuspensionCaseIdOrderByCreatedAtAsc(c.getId())) {
            if (row.requeue()) count++;
        }
        if (count > 0) {
            audit.record(AuditAction.S3_DECISION_REQUEUED, "SUSPENSION_CASE", c.getId(), Map.of("deliveries", count));
        }
        return count;
    }

    /** SHA-256 of the received fields, to detect a reused Idempotency-Key with a different payload. */
    static String payloadHash(SuspensionCase.Incident i) {
        String canonical = String.join("\u001f",
                Objects.toString(i.incidentId(), ""), Objects.toString(i.aiId(), ""),
                Objects.toString(i.certificateId(), ""), Objects.toString(i.riskClass(), ""),
                Objects.toString(i.severity(), ""), Objects.toString(i.establishmentId(), ""),
                Objects.toString(i.qualifiedAt(), ""), Objects.toString(i.summary(), ""));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found.");
    }
}
