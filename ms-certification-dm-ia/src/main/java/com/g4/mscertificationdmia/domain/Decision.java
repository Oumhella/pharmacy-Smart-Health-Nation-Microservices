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
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

/**
 * A committee decision (spec 5.3 rule 4, 10.6). Append-only: never updated or deleted (a database trigger
 * enforces it too). A new decision for the same AI gets the next {@code versionNo}.
 */
@Entity
@Immutable
@Table(name = "decision")
public class Decision implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "ai_id", nullable = false)
    private String aiId;

    @Column(name = "dossier_id")
    private UUID dossierId;

    @Column(name = "registry_entry_id")
    private UUID registryEntryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DecisionKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DecisionOutcome outcome;

    @Column(nullable = false)
    private String justification;

    @Column(name = "decided_by_uid", nullable = false)
    private String decidedByUid;

    @Column(name = "decided_at", nullable = false)
    private Instant decidedAt;

    @Column(name = "version_no", nullable = false)
    private int versionNo;

    @Transient
    private boolean newEntity;

    protected Decision() {}

    public static Decision certification(String aiId, UUID dossierId, UUID registryEntryId, DecisionOutcome outcome,
                                         String justification, String decidedByUid, int versionNo) {
        return create(aiId, dossierId, registryEntryId, DecisionKind.CERTIFICATION, outcome, justification,
                decidedByUid, versionNo);
    }

    public static Decision suspensionReview(String aiId, UUID registryEntryId, DecisionOutcome outcome,
                                            String justification, String decidedByUid, int versionNo) {
        return create(aiId, null, registryEntryId, DecisionKind.SUSPENSION_REVIEW, outcome, justification,
                decidedByUid, versionNo);
    }

    private static Decision create(String aiId, UUID dossierId, UUID registryEntryId, DecisionKind kind,
                                   DecisionOutcome outcome, String justification, String decidedByUid,
                                   int versionNo) {
        var d = new Decision();
        d.id = UUID.randomUUID();
        d.aiId = aiId;
        d.dossierId = dossierId;
        d.registryEntryId = registryEntryId;
        d.kind = kind;
        d.outcome = outcome;
        d.justification = justification;
        d.decidedByUid = decidedByUid;
        d.decidedAt = Instant.now();
        d.versionNo = versionNo;
        d.newEntity = true;
        return d;
    }

    @PostPersist
    @PostLoad
    void markNotNew() { this.newEntity = false; }

    @Override public UUID getId() { return id; }
    @Override public boolean isNew() { return newEntity; }

    public String getAiId() { return aiId; }
    public UUID getDossierId() { return dossierId; }
    public UUID getRegistryEntryId() { return registryEntryId; }
    public DecisionKind getKind() { return kind; }
    public DecisionOutcome getOutcome() { return outcome; }
    public String getJustification() { return justification; }
    public String getDecidedByUid() { return decidedByUid; }
    public Instant getDecidedAt() { return decidedAt; }
    public int getVersionNo() { return versionNo; }
}
