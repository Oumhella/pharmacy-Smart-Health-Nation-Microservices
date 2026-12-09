package com.g4.msmdpclinique.integration.macert;

import com.g4.msmdpclinique.config.MacertProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Delivers the queued alerts to S3 (S3 doc §11.6): outside any request, one at a time, and a failure of S3 never
 * touches the reads that raised the alert. Retried after 1 min, 5 min, 15 min, then every hour, with the same
 * {@code Idempotency-Key} and body, until {@code giveUpAfter}.
 */
@Component
public class MacertAlertSender {

    private static final Logger log = LoggerFactory.getLogger(MacertAlertSender.class);
    private static final List<Duration> BACKOFF =
            List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15));
    private static final Duration LATER_BACKOFF = Duration.ofHours(1);

    private final MacertAlertRepository alerts;
    private final MacertClient client;
    private final MacertProperties properties;
    private final Clock clock;

    public MacertAlertSender(MacertAlertRepository alerts, MacertClient client, MacertProperties properties,
            Clock clock) {
        this.alerts = alerts;
        this.client = client;
        this.properties = properties;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${mdp.macert.send-interval:PT30S}", initialDelayString = "PT25S")
    public void scheduledDelivery() {
        try {
            deliverDue();
        } catch (RuntimeException e) {
            log.warn("delivery of S3 alerts failed, will retry at the next tick", e);
        }
    }

    /** One pass over the alerts that are due; returns how many S3 accepted. */
    public int deliverDue() {
        if (!properties.active()) {
            return 0;
        }
        int accepted = 0;
        Instant now = clock.instant();
        for (MacertAlert alert : alerts.findByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(
                MacertAlert.Status.PENDING, now)) {
            MacertClient.Outcome outcome = client.send(alert);
            switch (outcome.result()) {
                case SENT -> {
                    alerts.save(alert.sent());
                    accepted++;
                    log.info("alert {} accepted by S3", alert.id());
                }
                case REJECTED -> {
                    alerts.save(alert.failed("refused by S3: " + outcome.detail()));
                    log.warn("alert {} refused by S3 ({}), not resent", alert.id(), outcome.detail());
                }
                case RETRY -> retryOrGiveUp(alert, outcome.detail(), now);
            }
        }
        return accepted;
    }

    private void retryOrGiveUp(MacertAlert alert, String reason, Instant now) {
        if (Duration.between(alert.createdAt(), now).compareTo(properties.giveUpAfter()) > 0) {
            alerts.save(alert.failed("given up after " + properties.giveUpAfter() + ": " + reason));
            log.error("alert {} given up, S3 never accepted it ({})", alert.id(), reason);
            return;
        }
        Duration wait = alert.attempts() < BACKOFF.size() ? BACKOFF.get(alert.attempts()) : LATER_BACKOFF;
        alerts.save(alert.retryAt(now.plus(wait), reason));
        log.warn("alert {} not delivered ({}), next try in {}", alert.id(), reason, wait);
    }
}
