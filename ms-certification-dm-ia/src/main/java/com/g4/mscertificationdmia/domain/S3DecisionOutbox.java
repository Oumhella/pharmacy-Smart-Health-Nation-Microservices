package com.g4.mscertificationdmia.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A decision to deliver to S3 (POST /api/v1/macert/incidents/{incident}/decisions-s2), written in the same
 * transaction as the business change and sent later by the dispatcher (outbox pattern). Delivery is retried with
 * the same Idempotency-Key, so S3 records it once.
 */
@Entity
@Table(name = "s3_decision_outbox")
public class S3DecisionOutbox implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "suspension_case_id", nullable = false)
    private UUID suspensionCaseId;

    @Column(name = "incident_id", nullable = false)
    private String incidentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private S3Decision decision;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private Map<String, Object> payload;

    @Column(name = "idempotency_key", nullable = false, unique = true)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OutboxStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "acknowledged_at")
    private Instant acknowledgedAt;

    @Transient
    private boolean newEntity;

    protected S3DecisionOutbox() {}

    public static S3DecisionOutbox pending(UUID suspensionCaseId, String incidentId, S3Decision decision,
                                           Map<String, Object> payload, String idempotencyKey) {
        var o = new S3DecisionOutbox();
        o.id = UUID.randomUUID();
        o.suspensionCaseId = suspensionCaseId;
        o.incidentId = incidentId;
        o.decision = decision;
        o.payload = payload;
        o.idempotencyKey = idempotencyKey;
        o.status = OutboxStatus.EN_ATTENTE;
        o.createdAt = Instant.now();
        o.nextAttemptAt = o.createdAt;
        o.newEntity = true;
        return o;
    }

    public void acknowledged() {
        this.attempts++;
        this.status = OutboxStatus.ACQUITTE;
        this.acknowledgedAt = Instant.now();
        this.lastError = null;
    }

    public void retryAt(Instant when, String error) {
        this.attempts++;
        this.nextAttemptAt = when;
        this.lastError = truncate(error);
    }

    public void failed(String error) {
        this.attempts++;
        this.status = OutboxStatus.ECHEC;
        this.lastError = truncate(error);
    }

    /** Manual relaunch of a delivery that ended in ECHEC. */
    public boolean requeue() {
        if (status != OutboxStatus.ECHEC) return false;
        this.status = OutboxStatus.EN_ATTENTE;
        this.nextAttemptAt = Instant.now();
        return true;
    }

    private static String truncate(String s) {
        if (s == null) return null;
        return s.length() <= 500 ? s : s.substring(0, 500);
    }

    @PrePersist
    @PreUpdate
    void touch() { this.updatedAt = Instant.now(); }

    @PostPersist
    @PostLoad
    void markNotNew() { this.newEntity = false; }

    @Override public UUID getId() { return id; }
    @Override public boolean isNew() { return newEntity; }

    public UUID getSuspensionCaseId() { return suspensionCaseId; }
    public String getIncidentId() { return incidentId; }
    public S3Decision getDecision() { return decision; }
    public Map<String, Object> getPayload() { return payload; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public OutboxStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public String getLastError() { return lastError; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Instant getAcknowledgedAt() { return acknowledgedAt; }
}
