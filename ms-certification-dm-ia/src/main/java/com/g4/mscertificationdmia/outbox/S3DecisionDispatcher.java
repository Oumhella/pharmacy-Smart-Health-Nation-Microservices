package com.g4.mscertificationdmia.outbox;

import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.config.S2Properties;
import com.g4.mscertificationdmia.domain.S3DecisionOutbox;
import com.g4.mscertificationdmia.persistence.S3DecisionOutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sends the queued decisions to S3 (S3 contract v2.3 §10.5, retry rules of §11.6): after 1 min, 5 min, 15 min,
 * then every hour for 24 h, always with the same Idempotency-Key; a permanent refusal (4xx) or an exhausted retry
 * window ends in ECHEC, visible on the suspension case and relaunchable by an agent or a committee member.
 * A row is locked with SKIP LOCKED while it is sent, so it is never delivered twice concurrently.
 */
@Component
public class S3DecisionDispatcher {

    private static final Logger log = LoggerFactory.getLogger(S3DecisionDispatcher.class);
    private static final int BATCH = 20;
    private static final int MAX_BATCHES = 50;

    private final S3DecisionOutboxRepository outbox;
    private final S3Client s3;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Duration retryWindow;

    public S3DecisionDispatcher(S3DecisionOutboxRepository outbox, S3Client s3, AuditService audit,
                                TransactionTemplate tx, Clock clock, S2Properties.S3 props) {
        this.outbox = outbox;
        this.s3 = s3;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
        this.retryWindow = Duration.ofHours(props.retryWindowHours());
    }

    /**
     * Delivers every decision that is due, batch after batch, so a backlog never delays the newest ones to the next
     * run. A processed row always leaves the due set (delivered, failed or rescheduled later); rows locked by another
     * dispatcher are skipped. Bounded by MAX_BATCHES per run. Returns the number of rows processed.
     */
    public int dispatchDue() {
        if (!s3.isConfigured()) {
            log.debug("S3_BASE_URL not set: decisions stay queued");
            return 0;
        }
        int processed = 0;
        for (int batch = 0; batch < MAX_BATCHES; batch++) {
            List<UUID> due = outbox.findDueIds(Instant.now(clock), BATCH);
            int inBatch = 0;
            for (UUID id : due) {
                try {
                    Boolean done = tx.execute(s -> outbox.lockIfPending(id).map(this::send).orElse(false));
                    if (Boolean.TRUE.equals(done)) inBatch++;
                } catch (RuntimeException e) {
                    log.error("Delivery of outbox row {} failed unexpectedly: {}", id, e.getClass().getSimpleName());
                }
            }
            processed += inBatch;
            if (due.size() < BATCH || inBatch == 0) break;      // nothing more due, or only rows locked elsewhere
        }
        return processed;
    }

    private boolean send(S3DecisionOutbox row) {
        S3Client.Outcome outcome = s3.deliver(row.getIncidentId(), row.getPayload(), row.getIdempotencyKey());
        Instant now = Instant.now(clock);
        switch (outcome.result()) {
            case DELIVERED -> {
                row.acknowledged();
                audit.recordSystem(AuditAction.S3_DECISION_ACKNOWLEDGED, "SUSPENSION_CASE", row.getSuspensionCaseId(),
                        Map.of("decision", row.getDecision().name(), "incidentId", row.getIncidentId()));
            }
            case RETRY -> {
                Instant next = now.plus(RetrySchedule.delayAfter(row.getAttempts() + 1));
                if (next.isAfter(row.getCreatedAt().plus(retryWindow))) {
                    fail(row, "Retry window exhausted. Last error: " + outcome.detail());
                } else {
                    row.retryAt(next, outcome.detail());
                    log.warn("Decision {} for incident {} not delivered ({}); next attempt at {}",
                            row.getDecision(), row.getIncidentId(), outcome.detail(), next);
                }
            }
            case PERMANENT_FAILURE -> fail(row, outcome.detail());
        }
        outbox.save(row);
        return true;
    }

    private void fail(S3DecisionOutbox row, String detail) {
        row.failed(detail);
        log.error("Decision {} for incident {} could not be delivered to S3: {}",
                row.getDecision(), row.getIncidentId(), detail);
        audit.recordSystem(AuditAction.S3_DECISION_FAILED, "SUSPENSION_CASE", row.getSuspensionCaseId(),
                Map.of("decision", row.getDecision().name(), "incidentId", row.getIncidentId(), "error", detail));
    }

    /** Delays between attempts (contract §11.6): 1 min, 5 min, 15 min, then every hour. */
    static final class RetrySchedule {
        private RetrySchedule() {}

        static Duration delayAfter(int attempts) {
            return switch (attempts) {
                case 1 -> Duration.ofMinutes(1);
                case 2 -> Duration.ofMinutes(5);
                case 3 -> Duration.ofMinutes(15);
                default -> Duration.ofHours(1);
            };
        }
    }
}
