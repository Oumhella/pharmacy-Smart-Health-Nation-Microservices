package com.g4.mscertificationdmia.scheduler;

import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.ComplementRequest;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.persistence.ComplementRequestRepository;
import com.g4.mscertificationdmia.persistence.DossierRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Hourly (spec 4.5, 9.6): a dossier whose complement was not answered before its deadline (15 days by default)
 * moves COMPLEMENT_REQUESTED -> EXPIRED (final). Each change is audited.
 */
@Component
public class ComplementExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(ComplementExpiryJob.class);

    private final ComplementRequestRepository complements;
    private final DossierRepository dossiers;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    public ComplementExpiryJob(ComplementRequestRepository complements, DossierRepository dossiers,
                               AuditService audit, TransactionTemplate tx, Clock clock) {
        this.complements = complements;
        this.dossiers = dossiers;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
    }

    /** Returns the number of dossiers moved to EXPIRED. */
    public int run() {
        Instant now = Instant.now(clock);
        List<UUID> dossierIds = tx.execute(s -> complements.findByAnsweredAtIsNullAndDueAtBefore(now).stream()
                .map(ComplementRequest::getDossierId).distinct().toList());
        int expired = 0;
        for (UUID id : dossierIds == null ? List.<UUID>of() : dossierIds) {
            try {
                if (Boolean.TRUE.equals(tx.execute(s -> expire(id, now)))) expired++;
            } catch (RuntimeException e) {
                log.error("Could not expire dossier {}: {}", id, e.getClass().getSimpleName());
            }
        }
        if (expired > 0) {
            int count = expired;
            tx.executeWithoutResult(s -> audit.recordSystem(AuditAction.COMPLEMENT_EXPIRY_JOB_RUN, "JOB",
                    "ComplementExpiryJob", Map.of("expired", count)));
        }
        return expired;
    }

    private boolean expire(UUID dossierId, Instant now) {
        CertificationDossier dossier = dossiers.findByIdForUpdate(dossierId).orElse(null);
        if (dossier == null || dossier.getStatus() != DossierStatus.COMPLEMENT_REQUESTED) return false;
        // re-check under the lock: the researcher may have answered in the meantime
        ComplementRequest open = complements.findFirstByDossierIdAndAnsweredAtIsNullOrderByRoundDesc(dossierId)
                .orElse(null);
        if (open == null || !open.getDueAt().isBefore(now)) return false;
        dossier.transitionTo(DossierStatus.EXPIRED);
        audit.recordSystem(AuditAction.DOSSIER_EXPIRED, "DOSSIER", dossierId, Map.of(
                "from", DossierStatus.COMPLEMENT_REQUESTED.name(), "to", DossierStatus.EXPIRED.name(),
                "complementId", Objects.toString(open.getId()), "round", open.getRound(),
                "dueAt", open.getDueAt().toString()));
        return true;
    }
}
