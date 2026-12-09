package com.g4.msaigrc.persistence.entity;

import com.g4.msaigrc.domain.RiskClass;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "risk_classification")
public class RiskClassificationEntity {
    @Id
    private UUID id;
    @Column(name = "ai_system_id", nullable = false, unique = true)
    private UUID aiSystemId;
    @Enumerated(EnumType.STRING)
    @Column(name = "auto_class", nullable = false, length = 16)
    private RiskClass autoClass;
    @Enumerated(EnumType.STRING)
    @Column(name = "validated_class", length = 16)
    private RiskClass validatedClass;
    @Column(name = "validated_by_uid", length = 128)
    private String validatedByUid;
    @Column(name = "validated_at")
    private Instant validatedAt;
    @Column(columnDefinition = "text")
    private String justification;
    @Column(nullable = false)
    private boolean overridden;

    protected RiskClassificationEntity() { }

    public RiskClassificationEntity(UUID id, UUID aiSystemId, RiskClass autoClass) {
        this.id = id;
        this.aiSystemId = aiSystemId;
        this.autoClass = autoClass;
        this.overridden = false;
    }

    public UUID getId() { return id; }
    public UUID getAiSystemId() { return aiSystemId; }
    public RiskClass getAutoClass() { return autoClass; }
    public RiskClass getValidatedClass() { return validatedClass; }
    public String getValidatedByUid() { return validatedByUid; }
    public Instant getValidatedAt() { return validatedAt; }
    public String getJustification() { return justification; }
    public boolean isOverridden() { return overridden; }

    public void validate(RiskClass riskClass, String agentUid, String justification) {
        this.validatedClass = riskClass;
        this.validatedByUid = agentUid;
        this.validatedAt = Instant.now();
        this.justification = justification;
        this.overridden = riskClass != autoClass;
    }
}
