package com.g4.msaigrc.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "audit_event")
public class AuditEventEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
    @Column(name = "actor_uid", nullable = false, length = 128)
    private String actorUid;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "actor_roles", nullable = false, columnDefinition = "jsonb")
    private List<String> actorRoles;
    @Column(nullable = false, length = 64)
    private String action;
    @Column(name = "entity_type", nullable = false, length = 64)
    private String entityType;
    @Column(name = "entity_id", nullable = false)
    private UUID entityId;
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> details;
    @Column(name = "correlation_id", nullable = false, length = 64)
    private String correlationId;

    protected AuditEventEntity() { }

    public AuditEventEntity(String actorUid, List<String> actorRoles, String action, String entityType,
                            UUID entityId, Map<String, Object> details, String correlationId) {
        this.occurredAt = Instant.now();
        this.actorUid = actorUid;
        this.actorRoles = List.copyOf(actorRoles);
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.details = Map.copyOf(details);
        this.correlationId = correlationId;
    }

    public Long getId() { return id; }
    public Instant getOccurredAt() { return occurredAt; }
    public String getActorUid() { return actorUid; }
    public List<String> getActorRoles() { return actorRoles; }
    public String getAction() { return action; }
    public String getEntityType() { return entityType; }
    public UUID getEntityId() { return entityId; }
    public Map<String, Object> getDetails() { return details; }
    public String getCorrelationId() { return correlationId; }
}
