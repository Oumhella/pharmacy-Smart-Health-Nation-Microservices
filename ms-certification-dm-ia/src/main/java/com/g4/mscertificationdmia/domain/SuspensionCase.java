package com.g4.mscertificationdmia.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/**
 * A suspension review opened by M2 (spec 4.4, S3 contract v2.3 10.2). One case per S3 incident.
 * OPEN -> CONFIRMED (registry entry suspended) | MAINTAINED (nothing changes but the recorded decision).
 */
@Entity
@Table(name = "suspension_case")
public class SuspensionCase implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "reference_s2", nullable = false, unique = true)
    private String referenceS2;

    @Column(name = "registry_entry_id", nullable = false)
    private UUID registryEntryId;

    @Column(name = "incident_id", nullable = false, unique = true)
    private String incidentId;

    @Column(name = "idempotency_key", nullable = false)
    private String idempotencyKey;

    @Column(name = "payload_hash", nullable = false)
    private String payloadHash;

    @Column(name = "ai_id", nullable = false)
    private String aiId;

    @Column(name = "certificate_id")
    private String certificateId;

    @Column(name = "risk_class_s3")
    private String riskClassS3;

    @Column(name = "establishment_id")
    private String establishmentId;

    /** S3 "gravite": GRAVE or CRITIQUE. */
    @Column(nullable = false)
    private String severity;

    /** S3 "resume". */
    private String summary;

    /** S3 "date_qualification". */
    @Column(name = "occurred_at")
    private Instant occurredAt;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    /** The calling service (sub of its client_credentials token), e.g. ms-macert-soc. */
    @Column(name = "received_from_uid", nullable = false)
    private String receivedFrom;

    @Column(name = "already_suspended", nullable = false)
    private boolean alreadySuspended;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SuspensionStatus status;

    @Column(name = "resolved_by_uid")
    private String resolvedByUid;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "decision_id")
    private UUID decisionId;

    @Transient
    private boolean newEntity;

    protected SuspensionCase() {}

    public record Incident(String incidentId, String aiId, String certificateId, String riskClass, String severity,
                           String establishmentId, Instant qualifiedAt, String summary) {}

    public static SuspensionCase open(Incident incident, RegistryEntry entry, String referenceS2,
                                      String idempotencyKey, String payloadHash, String caller) {
        var c = new SuspensionCase();
        c.id = UUID.randomUUID();
        c.referenceS2 = referenceS2;
        c.registryEntryId = entry.getId();
        c.incidentId = incident.incidentId();
        c.idempotencyKey = idempotencyKey;
        c.payloadHash = payloadHash;
        c.aiId = incident.aiId();
        c.certificateId = incident.certificateId();
        c.riskClassS3 = incident.riskClass();
        c.establishmentId = incident.establishmentId();
        c.severity = incident.severity();
        c.summary = incident.summary();
        c.occurredAt = incident.qualifiedAt();
        c.receivedAt = Instant.now();
        c.receivedFrom = caller;
        c.status = SuspensionStatus.OPEN;
        c.newEntity = true;
        return c;
    }

    /**
     * The certification was already suspended when the incident arrived: nothing to review, the case is recorded
     * as CONFIRMED and linked to the decision that suspended the entry.
     */
    public void markAlreadySuspended(UUID lastDecisionId) {
        this.alreadySuspended = true;
        this.status = SuspensionStatus.CONFIRMED;
        this.decisionId = lastDecisionId;
        this.resolvedAt = Instant.now();
        this.resolvedByUid = "system";
    }

    public void resolve(SuspensionStatus outcome, Decision decision, String committeeUid) {
        this.status = outcome;
        this.decisionId = decision.getId();
        this.resolvedByUid = committeeUid;
        this.resolvedAt = Instant.now();
    }

    @PostPersist
    @PostLoad
    void markNotNew() { this.newEntity = false; }

    @Override public UUID getId() { return id; }
    @Override public boolean isNew() { return newEntity; }

    public String getReferenceS2() { return referenceS2; }
    public UUID getRegistryEntryId() { return registryEntryId; }
    public String getIncidentId() { return incidentId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getPayloadHash() { return payloadHash; }
    public String getAiId() { return aiId; }
    public String getCertificateId() { return certificateId; }
    public String getRiskClassS3() { return riskClassS3; }
    public String getEstablishmentId() { return establishmentId; }
    public String getSeverity() { return severity; }
    public String getSummary() { return summary; }
    public Instant getOccurredAt() { return occurredAt; }
    public Instant getReceivedAt() { return receivedAt; }
    public String getReceivedFrom() { return receivedFrom; }
    public boolean isAlreadySuspended() { return alreadySuspended; }
    public SuspensionStatus getStatus() { return status; }
    public String getResolvedByUid() { return resolvedByUid; }
    public Instant getResolvedAt() { return resolvedAt; }
    public UUID getDecisionId() { return decisionId; }
}
