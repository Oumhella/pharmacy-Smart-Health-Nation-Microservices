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
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * The public face of a certified AI (spec 5.1, 6.1). One entry per aiId (one aiId = one AI version).
 * Status CERTIFIED <-> SUSPENDED. The AI data is a copy of the S1 snapshot taken in the dossier.
 */
@Entity
@Table(name = "registry_entry")
public class RegistryEntry implements Persistable<UUID> {

    public static final String REASON_INCIDENT = "INCIDENT_GRAVE";
    public static final String REASON_RECERTIFICATION_FAILED = "RECERTIFICATION_FAILED";

    @Id
    private UUID id;

    @Column(name = "ai_id", nullable = false, unique = true)
    private String aiId;

    @Column(name = "certificate_number", nullable = false, unique = true)
    private String certificateNumber;

    @Column(name = "ai_version")
    private String aiVersion;

    @Column(name = "ai_name", nullable = false)
    private String aiName;

    @Column(nullable = false)
    private String organization;

    @Column(name = "public_sector", nullable = false)
    private boolean publicSector;

    @Column(name = "certification_required", nullable = false)
    private boolean certificationRequired;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_class", nullable = false)
    private RiskClass riskClass;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RegistryStatus status;

    @Column(name = "certified_at")
    private LocalDate certifiedAt;

    @Column(name = "next_recertification_at")
    private LocalDate nextRecertificationAt;

    @Column(name = "suspended_at")
    private Instant suspendedAt;

    @Column(name = "suspension_reason")
    private String suspensionReason;

    @Column(name = "last_decision_id")
    private UUID lastDecisionId;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Transient
    private boolean newEntity;

    protected RegistryEntry() {}

    /** First certification of an AI: copies the dossier's S1 snapshot. */
    public static RegistryEntry certify(CertificationDossier dossier, String certificateNumber, LocalDate today,
                                        int periodMonths) {
        var e = new RegistryEntry();
        e.id = UUID.randomUUID();
        e.aiId = dossier.getAiId();
        e.certificateNumber = certificateNumber;
        e.copySnapshot(dossier);
        e.status = RegistryStatus.CERTIFIED;
        e.certifiedAt = today;
        e.nextRecertificationAt = today.plusMonths(periodMonths);
        e.newEntity = true;
        return e;
    }

    /** Successful re-certification: new dates, back to CERTIFIED, suspension cleared. */
    public void recertify(CertificationDossier dossier, LocalDate today, int periodMonths) {
        copySnapshot(dossier);
        this.status = RegistryStatus.CERTIFIED;
        this.certifiedAt = today;
        this.nextRecertificationAt = today.plusMonths(periodMonths);
        this.suspendedAt = null;
        this.suspensionReason = null;
    }

    /** Idempotent: an already suspended entry keeps its first suspension date and reason. */
    public void suspend(String reason) {
        if (status == RegistryStatus.SUSPENDED) return;
        this.status = RegistryStatus.SUSPENDED;
        this.suspendedAt = Instant.now();
        this.suspensionReason = reason;
    }

    public void pointTo(Decision decision) {
        this.lastDecisionId = decision.getId();
    }

    private void copySnapshot(CertificationDossier d) {
        this.aiVersion = d.getAiVersion();
        this.aiName = d.getAiNameSnapshot();
        this.organization = d.getOrganizationSnapshot();
        this.publicSector = d.isPublicSector();
        this.certificationRequired = d.isCertificationRequired();
        this.riskClass = d.getRiskClassSnapshot();
    }

    @PrePersist
    @PreUpdate
    void touch() { this.updatedAt = Instant.now(); }

    @PostPersist
    @PostLoad
    void markNotNew() { this.newEntity = false; }

    @Override public UUID getId() { return id; }
    @Override public boolean isNew() { return newEntity; }

    public String getAiId() { return aiId; }
    public String getCertificateNumber() { return certificateNumber; }
    public String getAiVersion() { return aiVersion; }
    public String getAiName() { return aiName; }
    public String getOrganization() { return organization; }
    public boolean isPublicSector() { return publicSector; }
    public boolean isCertificationRequired() { return certificationRequired; }
    public RiskClass getRiskClass() { return riskClass; }
    public RegistryStatus getStatus() { return status; }
    public LocalDate getCertifiedAt() { return certifiedAt; }
    public LocalDate getNextRecertificationAt() { return nextRecertificationAt; }
    public Instant getSuspendedAt() { return suspendedAt; }
    public String getSuspensionReason() { return suspensionReason; }
    public UUID getLastDecisionId() { return lastDecisionId; }
    public Instant getUpdatedAt() { return updatedAt; }
}
