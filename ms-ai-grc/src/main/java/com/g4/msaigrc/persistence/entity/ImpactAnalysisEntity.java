package com.g4.msaigrc.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "impact_analysis")
public class ImpactAnalysisEntity {
    @Id
    private UUID id;
    @Column(name = "ai_system_id", nullable = false)
    private UUID aiSystemId;
    @Column(nullable = false, columnDefinition = "text")
    private String content;
    @Column(name = "cndp_opinion", columnDefinition = "text")
    private String cndpOpinion;
    @Column(name = "cndp_opinion_at")
    private Instant cndpOpinionAt;
    @Column(name = "created_by_uid", nullable = false, length = 128)
    private String createdByUid;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected ImpactAnalysisEntity() { }

    public ImpactAnalysisEntity(UUID id, UUID aiSystemId, String content, String createdByUid) {
        this.id = id;
        this.aiSystemId = aiSystemId;
        this.content = content;
        this.createdByUid = createdByUid;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public UUID getAiSystemId() { return aiSystemId; }
    public String getContent() { return content; }
    public String getCndpOpinion() { return cndpOpinion; }
    public Instant getCndpOpinionAt() { return cndpOpinionAt; }
    public String getCreatedByUid() { return createdByUid; }
    public Instant getCreatedAt() { return createdAt; }

    public void recordCndpOpinion(String opinion) {
        this.cndpOpinion = opinion;
        this.cndpOpinionAt = Instant.now();
    }
}
