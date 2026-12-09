package com.g4.msaigrc.persistence.entity;

import com.g4.msaigrc.domain.AiSystemStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "ai_system")
public class AiSystemEntity {
    @Id
    private UUID id;
    @Column(name = "owner_uid", nullable = false, length = 128)
    private String ownerUid;
    @Column(length = 200)
    private String name;
    @Column(name = "version_label", length = 200)
    private String versionLabel;
    @Column(length = 200)
    private String organization;
    @Column(name = "public_sector", nullable = false)
    private boolean publicSector;
    @Column(name = "intended_use", columnDefinition = "text")
    private String intendedUse;
    @Column(name = "training_data_source", columnDefinition = "text")
    private String trainingDataSource;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private AiSystemStatus status;
    @Column(name = "declared_at", nullable = false)
    private Instant declaredAt;
    @Column(name = "submitted_at")
    private Instant submittedAt;
    @Column(name = "incomplete_since")
    private Instant incompleteSince;
    @Column(name = "incomplete_deadline")
    private Instant incompleteDeadline;
    @Column(name = "registered_at")
    private Instant registeredAt;
    @Column(name = "rejection_reason", columnDefinition = "text")
    private String rejectionReason;
    @Column(name = "assigned_agent_uid", length = 128)
    private String assignedAgentUid;
    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    protected AiSystemEntity() { }

    public AiSystemEntity(UUID id, String ownerUid, String name, String versionLabel, String organization,
                          boolean publicSector, String intendedUse, String trainingDataSource, AiSystemStatus status) {
        this.id = id;
        this.ownerUid = ownerUid;
        this.name = name;
        this.versionLabel = versionLabel;
        this.organization = organization;
        this.publicSector = publicSector;
        this.intendedUse = intendedUse;
        this.trainingDataSource = trainingDataSource;
        this.status = status;
        this.declaredAt = Instant.now();
        this.submittedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getOwnerUid() { return ownerUid; }
    public String getName() { return name; }
    public String getVersionLabel() { return versionLabel; }
    public String getOrganization() { return organization; }
    public boolean isPublicSector() { return publicSector; }
    public String getIntendedUse() { return intendedUse; }
    public String getTrainingDataSource() { return trainingDataSource; }
    public AiSystemStatus getStatus() { return status; }
    public Instant getDeclaredAt() { return declaredAt; }
    public Instant getSubmittedAt() { return submittedAt; }
    public Instant getIncompleteSince() { return incompleteSince; }
    public Instant getIncompleteDeadline() { return incompleteDeadline; }
    public Instant getRegisteredAt() { return registeredAt; }
    public String getRejectionReason() { return rejectionReason; }
    public String getAssignedAgentUid() { return assignedAgentUid; }
    public long getRowVersion() { return rowVersion; }

    public void claim(String agentUid) { this.assignedAgentUid = agentUid; }
    public void reject(String reason) { this.rejectionReason = reason; }

    public void updateDeclarationFields(String name, String versionLabel, String organization,
                                        boolean publicSector, String intendedUse, String trainingDataSource) {
        this.name = name;
        this.versionLabel = versionLabel;
        this.organization = organization;
        this.publicSector = publicSector;
        this.intendedUse = intendedUse;
        this.trainingDataSource = trainingDataSource;
    }

    public void transitionTo(AiSystemStatus nextStatus, int declarationDeadlineDays) {
        this.status = nextStatus;
        if (nextStatus == AiSystemStatus.SUBMITTED) {
            this.submittedAt = Instant.now();
            this.incompleteSince = null;
            this.incompleteDeadline = null;
        }
        if (nextStatus == AiSystemStatus.INCOMPLETE) {
            this.incompleteSince = Instant.now();
            this.incompleteDeadline = incompleteSince.plus(declarationDeadlineDays, ChronoUnit.DAYS);
        }
        if (nextStatus == AiSystemStatus.REGISTERED && registeredAt == null) {
            this.registeredAt = Instant.now();
        }
    }
}
