package com.g4.msmdpclinique.integration.macert;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/**
 * One alert waiting for, or already given to, S3: the outbox row. Operational data, not an AuditEvent
 * (conventions.md §1). The id is the {@code Idempotency-Key} S3 sees, and {@code payload} the exact JSON text
 * sent, kept so every resend is byte-identical (S3 answers 409 to the same key with a different body).
 */
@Document("macert_alerts")
public record MacertAlert(
        @Id String id,
        @Field("compte_uid") String compteUid,
        String type,
        String rule,
        @Field("created_at") Instant createdAt,
        String payload,
        Status status,
        int attempts,
        @Field("next_attempt_at") Instant nextAttemptAt,
        @Field("last_error") String lastError) {

    public enum Status { PENDING, SENT, FAILED }

    private static final int MAX_ID_LENGTH = 128;

    /** {@code mdp-<type>-<uid>-<epoch second>}: unique per type, account and detection, at most 128 characters. */
    static String idempotencyKey(String type, String uid, Instant detected) {
        String suffix = "-" + detected.getEpochSecond();
        String prefix = "mdp-" + type + "-";
        String safe = uid.replaceAll("[^A-Za-z0-9._-]", "_");
        int room = MAX_ID_LENGTH - prefix.length() - suffix.length();
        return prefix + (safe.length() > room ? safe.substring(0, room) : safe) + suffix;
    }

    public static MacertAlert pending(String id, String compteUid, String type, String rule, Instant now,
            String payload) {
        return new MacertAlert(id, compteUid, type, rule, now, payload, Status.PENDING, 0, now, null);
    }

    public MacertAlert sent() {
        return new MacertAlert(id, compteUid, type, rule, createdAt, payload, Status.SENT, attempts + 1, null, null);
    }

    public MacertAlert retryAt(Instant next, String error) {
        return new MacertAlert(id, compteUid, type, rule, createdAt, payload, Status.PENDING, attempts + 1, next,
                error);
    }

    public MacertAlert failed(String error) {
        return new MacertAlert(id, compteUid, type, rule, createdAt, payload, Status.FAILED, attempts + 1, null,
                error);
    }
}
