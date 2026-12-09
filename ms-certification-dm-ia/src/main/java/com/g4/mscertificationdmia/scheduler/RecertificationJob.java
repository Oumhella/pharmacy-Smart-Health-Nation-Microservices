package com.g4.mscertificationdmia.scheduler;

import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.domain.RegistryEntry;
import com.g4.mscertificationdmia.domain.RegistryStatus;
import com.g4.mscertificationdmia.persistence.RegistryEntryRepository;
import com.g4.mscertificationdmia.service.RecertificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Daily at 02:00 (spec 4.3, 9.6): a RECERTIFICATION dossier for every CERTIFIED entry whose date has come.
 * Idempotent (unique (recert_entry_id, recert_due_date)); no outgoing call; one transaction per entry so one bad
 * entry never blocks the others.
 */
@Component
public class RecertificationJob {

    private static final Logger log = LoggerFactory.getLogger(RecertificationJob.class);

    private final RegistryEntryRepository registry;
    private final RecertificationService recertification;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    public RecertificationJob(RegistryEntryRepository registry, RecertificationService recertification,
                              AuditService audit, TransactionTemplate tx, Clock clock) {
        this.registry = registry;
        this.recertification = recertification;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
    }

    /** Returns the number of re-certification dossiers created. */
    public int run() {
        LocalDate today = LocalDate.now(clock);
        List<UUID> found = tx.execute(s -> registry.findDue(RegistryStatus.CERTIFIED, today).stream()
                .map(RegistryEntry::getId).toList());
        List<UUID> due = found == null ? List.of() : found;
        int created = 0;
        for (UUID id : due) {
            try {
                if (recertification.startScheduled(id)) created++;
            } catch (RuntimeException e) {
                log.error("Re-certification could not be started for registry entry {}: {}", id,
                        e.getClass().getSimpleName());
            }
        }
        int count = created;
        if (!due.isEmpty()) {
            tx.executeWithoutResult(s -> audit.recordSystem(AuditAction.RECERTIFICATION_JOB_RUN, "JOB",
                    "RecertificationJob", Map.of("due", due.size(), "created", count, "date", today.toString())));
        }
        log.info("Re-certification job: {} entries due, {} dossiers created", due.size(), count);
        return count;
    }
}
