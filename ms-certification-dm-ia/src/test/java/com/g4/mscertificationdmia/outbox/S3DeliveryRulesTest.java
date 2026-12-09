package com.g4.mscertificationdmia.outbox;

import com.g4.mscertificationdmia.domain.OutboxStatus;
import com.g4.mscertificationdmia.domain.S3Decision;
import com.g4.mscertificationdmia.domain.S3DecisionOutbox;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class S3DeliveryRulesTest {

    @Test
    void retryDelaysFollowTheS3Contract() {
        assertThat(S3DecisionDispatcher.RetrySchedule.delayAfter(1)).isEqualTo(Duration.ofMinutes(1));
        assertThat(S3DecisionDispatcher.RetrySchedule.delayAfter(2)).isEqualTo(Duration.ofMinutes(5));
        assertThat(S3DecisionDispatcher.RetrySchedule.delayAfter(3)).isEqualTo(Duration.ofMinutes(15));
        assertThat(S3DecisionDispatcher.RetrySchedule.delayAfter(4)).isEqualTo(Duration.ofHours(1));
        assertThat(S3DecisionDispatcher.RetrySchedule.delayAfter(12)).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void outboxRowLifecycle() {
        S3DecisionOutbox row = S3DecisionOutbox.pending(UUID.randomUUID(), "INC-1", S3Decision.SUSPENDU,
                Map.of("decision", "SUSPENDU"), "DOS-CERT-2026-001-SUSPENDU");
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.EN_ATTENTE);

        row.retryAt(Instant.now().plusSeconds(60), "x".repeat(800));
        assertThat(row.getAttempts()).isEqualTo(1);
        assertThat(row.getLastError()).hasSize(500);                 // bounded
        assertThat(row.requeue()).isFalse();                         // only ECHEC rows can be requeued

        row.failed("S3 answered HTTP 422 REFERENCE_S2_INCONNUE");
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.ECHEC);
        assertThat(row.requeue()).isTrue();
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.EN_ATTENTE);

        row.acknowledged();
        assertThat(row.getStatus()).isEqualTo(OutboxStatus.ACQUITTE);
        assertThat(row.getAttempts()).isEqualTo(3);
        assertThat(row.getLastError()).isNull();
    }
}
