package com.g4.mscertificationdmia.scheduler;

import com.g4.mscertificationdmia.outbox.S3DecisionDispatcher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The only place where background jobs are triggered (spec 9.6). The bean exists only when
 * s2.scheduling.enabled=true, so switching scheduling off really switches every job off, even when a library
 * (Spring Cloud) enables @Scheduled processing on its own. Tests call the jobs directly.
 */
@Component
@ConditionalOnProperty(prefix = "s2.scheduling", name = "enabled", havingValue = "true", matchIfMissing = true)
class ScheduledTriggers {

    private final RecertificationJob recertification;
    private final ComplementExpiryJob complementExpiry;
    private final S3DecisionDispatcher dispatcher;

    ScheduledTriggers(RecertificationJob recertification, ComplementExpiryJob complementExpiry,
                      S3DecisionDispatcher dispatcher) {
        this.recertification = recertification;
        this.complementExpiry = complementExpiry;
        this.dispatcher = dispatcher;
    }

    /** Daily at 02:00 UTC: re-certification of the entries whose 24 months are over. */
    @Scheduled(cron = "${s2.recertification.cron:0 0 2 * * *}", zone = "UTC")
    void recertification() {
        recertification.run();
    }

    /** Hourly: dossiers whose complement deadline passed become EXPIRED. */
    @Scheduled(cron = "${s2.jobs.complement-expiry-cron:0 0 * * * *}", zone = "UTC")
    void complementExpiry() {
        complementExpiry.run();
    }

    /** Every 30 s by default: delivery of queued decisions to S3. */
    @Scheduled(fixedDelayString = "${s2.jobs.outbox-delay-ms:30000}", initialDelayString = "${s2.jobs.outbox-delay-ms:30000}")
    void dispatchDecisionsToS3() {
        dispatcher.dispatchDue();
    }
}
