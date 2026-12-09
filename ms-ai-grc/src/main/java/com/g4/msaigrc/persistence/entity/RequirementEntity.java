package com.g4.msaigrc.persistence.entity;

import com.g4.msaigrc.domain.RequirementCode;
import com.g4.msaigrc.domain.RequirementStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "requirement")
public class RequirementEntity {
    @Id
    private UUID id;
    @Column(name = "ai_system_id", nullable = false)
    private UUID aiSystemId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private RequirementCode code;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RequirementStatus status;
    @Column(columnDefinition = "text")
    private String comment;
    @Column(name = "checked_by_uid", length = 128)
    private String checkedByUid;
    @Column(name = "checked_at")
    private Instant checkedAt;

    protected RequirementEntity() { }

    public RequirementEntity(UUID id, UUID aiSystemId, RequirementCode code) {
        this.id = id;
        this.aiSystemId = aiSystemId;
        this.code = code;
        this.status = RequirementStatus.PENDING;
    }

    public UUID getId() { return id; }
    public UUID getAiSystemId() { return aiSystemId; }
    public RequirementCode getCode() { return code; }
    public RequirementStatus getStatus() { return status; }
    public String getComment() { return comment; }
    public String getCheckedByUid() { return checkedByUid; }
    public Instant getCheckedAt() { return checkedAt; }

    public void record(RequirementStatus status, String comment, String agentUid) {
        this.status = status;
        this.comment = comment;
        this.checkedByUid = agentUid;
        this.checkedAt = Instant.now();
    }
}
