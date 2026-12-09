package com.g4.mscertificationdmia.domain;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.integration.S1AiSystem;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

@Entity
@Table(name = "certification_dossier")
public class CertificationDossier {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DossierType type;

    @Column(name = "ai_id", nullable = false)
    private String aiId;

    @Column(name = "ai_version")
    private String aiVersion;

    @Column(name = "owner_uid", nullable = false)
    private String ownerUid;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DossierStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_class_snapshot", nullable = false)
    private RiskClass riskClassSnapshot;

    @Column(name = "ai_name_snapshot", nullable = false)
    private String aiNameSnapshot;

    @Column(name = "organization_snapshot", nullable = false)
    private String organizationSnapshot;

    @Column(name = "public_sector", nullable = false)
    private boolean publicSector;

    @Column(name = "certification_required", nullable = false)
    private boolean certificationRequired;

    @Column(name = "s1_read_at", nullable = false)
    private Instant s1ReadAt;

    @Column(name = "opened_at", nullable = false)
    private Instant openedAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "assigned_evaluator_uid")
    private String assignedEvaluatorUid;

    @Column(name = "complement_round", nullable = false)
    private int complementRound;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "previous_dossier_id")
    private UUID previousDossierId;

    @Column(name = "recert_entry_id")
    private UUID recertEntryId;

    @Column(name = "recert_due_date")
    private LocalDate recertDueDate;

    /** Option B: the researcher's prediction endpoint (validated against SSRF rules when registered). */
    @Column(name = "prediction_endpoint_url")
    private String predictionEndpointUrl;

    /** Option B metadata: encrypted API key, who registered it and when. Never returned by the API. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "prediction_endpoint_meta")
    private Map<String, Object> predictionEndpointMeta;

    @Version
    private long version;

    protected CertificationDossier() {}

    /**
     * Re-certification dossier (spec 4.3): created directly in IN_EVALUATION by the scheduler (or manually),
     * linked to the previous dossier and to the registry entry. No call to S1 here: the snapshot is copied from
     * the previous dossier; the evaluator re-reads S1 with their own token when creating the evaluation.
     */
    public static CertificationDossier recertificationFor(RegistryEntry entry, CertificationDossier previous,
                                                          LocalDate dueDate) {
        var d = new CertificationDossier();
        d.type = DossierType.RECERTIFICATION;
        d.aiId = entry.getAiId();
        d.aiVersion = previous.aiVersion;
        d.ownerUid = previous.ownerUid;
        d.status = DossierStatus.IN_EVALUATION;
        d.riskClassSnapshot = previous.riskClassSnapshot;
        d.aiNameSnapshot = previous.aiNameSnapshot;
        d.organizationSnapshot = previous.organizationSnapshot;
        d.publicSector = previous.publicSector;
        d.certificationRequired = previous.certificationRequired;
        d.s1ReadAt = previous.s1ReadAt;            // time of the last real read of S1
        d.previousDossierId = previous.id;
        d.recertEntryId = entry.getId();
        d.recertDueDate = dueDate;
        d.predictionEndpointUrl = previous.predictionEndpointUrl;
        d.predictionEndpointMeta = previous.predictionEndpointMeta;
        d.submittedAt = Instant.now();             // the instruction starts now
        return d;
    }

    /** M1 re-read before evaluating a re-certification dossier. */
    public void refreshSnapshot(S1AiSystem ai, RiskClass riskClass) {
        this.aiVersion = ai.version();
        this.riskClassSnapshot = riskClass;
        this.aiNameSnapshot = ai.name();
        this.organizationSnapshot = ai.organization();
        this.publicSector = ai.publicSector();
        this.certificationRequired = ai.certificationRequired();
        this.s1ReadAt = Instant.now();
    }

    /** Option B. Allowed while the dossier is still being instructed (not after the report). */
    public void registerPredictionEndpoint(String url, Map<String, Object> meta) {
        if (status.isTerminal() || status == DossierStatus.EVALUATED) {
            throw new DossierStateException("The prediction endpoint can no longer be changed in state " + status + ".");
        }
        this.predictionEndpointUrl = url;
        this.predictionEndpointMeta = meta;
    }

    /** Copies the S1 snapshot. certificationRequired is display only and never blocks anything. */
    public static CertificationDossier draftFrom(S1AiSystem ai, RiskClass riskClass, String ownerUid) {
        var d = new CertificationDossier();
        d.type = DossierType.INITIAL;
        d.aiId = ai.aiId();
        d.aiVersion = ai.version();
        d.ownerUid = ownerUid;
        d.status = DossierStatus.DRAFT;
        d.riskClassSnapshot = riskClass;
        d.aiNameSnapshot = ai.name();
        d.organizationSnapshot = ai.organization();
        d.publicSector = ai.publicSector();
        d.certificationRequired = ai.certificationRequired();
        d.s1ReadAt = Instant.now();
        return d;
    }

    /** The only way to change the status: validates the transition and stamps the dates. */
    public void transitionTo(DossierStatus next) {
        status.requireTransitionTo(next);
        status = next;
        Instant now = Instant.now();
        if (next == DossierStatus.SUBMITTED && submittedAt == null) submittedAt = now;
        if (next.isTerminal()) closedAt = now;
    }

    /** Assigns the evaluator, refreshes the S1 snapshot from M1, and moves SUBMITTED -> UNDER_REVIEW. */
    public void claim(String evaluatorUid, S1AiSystem ai, RiskClass riskClass) {
        transitionTo(DossierStatus.UNDER_REVIEW);
        this.assignedEvaluatorUid = evaluatorUid;
        this.aiVersion = ai.version();
        this.riskClassSnapshot = riskClass;
        this.aiNameSnapshot = ai.name();
        this.organizationSnapshot = ai.organization();
        this.publicSector = ai.publicSector();
        this.certificationRequired = ai.certificationRequired();
        this.s1ReadAt = Instant.now();
    }

    /** Moves UNDER_REVIEW -> COMPLEMENT_REQUESTED and increments the round counter up to maxRounds. */
    public int requestComplement(int maxRounds) {
        status.requireTransitionTo(DossierStatus.COMPLEMENT_REQUESTED);
        if (complementRound >= maxRounds) {
            throw new ApiException(HttpStatus.CONFLICT, "COMPLEMENT_LIMIT_REACHED",
                    "Maximum number of complement rounds (" + maxRounds + ") reached.");
        }
        transitionTo(DossierStatus.COMPLEMENT_REQUESTED);
        complementRound++;
        return complementRound;
    }

    /** Moves UNDER_REVIEW -> IN_EVALUATION. */
    public void acceptForEvaluation() {
        transitionTo(DossierStatus.IN_EVALUATION);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (openedAt == null) openedAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public DossierType getType() { return type; }
    public String getAiId() { return aiId; }
    public String getAiVersion() { return aiVersion; }
    public String getOwnerUid() { return ownerUid; }
    public DossierStatus getStatus() { return status; }
    public RiskClass getRiskClassSnapshot() { return riskClassSnapshot; }
    public String getAiNameSnapshot() { return aiNameSnapshot; }
    public String getOrganizationSnapshot() { return organizationSnapshot; }
    public boolean isPublicSector() { return publicSector; }
    public boolean isCertificationRequired() { return certificationRequired; }
    public Instant getS1ReadAt() { return s1ReadAt; }
    public Instant getOpenedAt() { return openedAt; }
    public Instant getSubmittedAt() { return submittedAt; }
    public Instant getClosedAt() { return closedAt; }
    public String getAssignedEvaluatorUid() { return assignedEvaluatorUid; }
    public int getComplementRound() { return complementRound; }
    public Instant getUpdatedAt() { return updatedAt; }
    public UUID getPreviousDossierId() { return previousDossierId; }
    public UUID getRecertEntryId() { return recertEntryId; }
    public LocalDate getRecertDueDate() { return recertDueDate; }
    public String getPredictionEndpointUrl() { return predictionEndpointUrl; }
    public Map<String, Object> getPredictionEndpointMeta() { return predictionEndpointMeta; }
    public long getVersion() { return version; }
}
