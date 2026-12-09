package com.g4.mscertificationdmia.audit;

import jakarta.persistence.*;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Map;

/** Append-only journal row. Never updated or deleted (triggers enforce it in the database too). */
@Entity
@Immutable
@Table(name = "audit_event")
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "actor_uid")
    private String actorUid;

    @Column(name = "actor_roles")
    private String actorRoles;

    @Column(nullable = false)
    private String action;

    @Column(name = "entity_type", nullable = false)
    private String entityType;

    @Column(name = "entity_id")
    private String entityId;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> details;

    @Column(name = "correlation_id")
    private String correlationId;

    @Column(name = "prev_hash")
    private String prevHash;

    private String hash;

    protected AuditEvent() {}

    AuditEvent(Instant occurredAt, String actorUid, String actorRoles, String action, String entityType,
               String entityId, Map<String, Object> details, String correlationId) {
        this.occurredAt = occurredAt;
        this.actorUid = actorUid;
        this.actorRoles = actorRoles;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.details = details;
        this.correlationId = correlationId;
    }

    void chain(String prevHash, String hash) {
        this.prevHash = prevHash;
        this.hash = hash;
    }

    public Long getId() { return id; }
    public Instant getOccurredAt() { return occurredAt; }
    public String getActorUid() { return actorUid; }
    public String getActorRoles() { return actorRoles; }
    public String getAction() { return action; }
    public String getEntityType() { return entityType; }
    public String getEntityId() { return entityId; }
    public Map<String, Object> getDetails() { return details; }
    public String getCorrelationId() { return correlationId; }
    public String getPrevHash() { return prevHash; }
    public String getHash() { return hash; }
}
