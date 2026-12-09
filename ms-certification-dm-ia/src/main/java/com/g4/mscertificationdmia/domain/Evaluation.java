package com.g4.mscertificationdmia.domain;

import com.g4.mscertificationdmia.api.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * One evaluation run of a dossier on a sealed test set (spec 4.2).
 * Manual (option A): PLANNED -> COMPLETED (results entered) -> FINALIZED.
 * Automated (option B): RUNNING -> COMPLETED | FAILED -> (retry) RUNNING ; COMPLETED -> FINALIZED.
 * Once FINALIZED the results and the report are frozen.
 */
@Entity
@Table(name = "evaluation")
public class Evaluation implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "dossier_id", nullable = false)
    private UUID dossierId;

    @Column(name = "test_set_id", nullable = false)
    private UUID testSetId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EvaluationMode mode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EvaluationStatus status;

    @Column(name = "started_by_uid", nullable = false)
    private String startedByUid;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "finalized_at")
    private Instant finalizedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> metrics;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> bias;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> robustness;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> report;

    private String notes;

    @Column(name = "error_message")
    private String errorMessage;

    @Transient
    private boolean newEntity;

    protected Evaluation() {}

    public static Evaluation create(UUID dossierId, UUID testSetId, EvaluationMode mode, String startedByUid) {
        var e = new Evaluation();
        e.id = UUID.randomUUID();
        e.dossierId = dossierId;
        e.testSetId = testSetId;
        e.mode = mode;
        e.status = mode == EvaluationMode.MANUAL ? EvaluationStatus.PLANNED : EvaluationStatus.RUNNING;
        e.startedByUid = startedByUid;
        e.startedAt = Instant.now();
        e.newEntity = true;
        return e;
    }

    /** Option A: (re-)enter the results. Allowed until the evaluation is finalized. */
    public void enterManualResults(Map<String, Object> metrics, Map<String, Object> bias,
                                   Map<String, Object> robustness, String notes) {
        if (mode != EvaluationMode.MANUAL) {
            throw conflict("Results can only be entered on a MANUAL evaluation.");
        }
        if (status != EvaluationStatus.PLANNED && status != EvaluationStatus.COMPLETED) {
            throw conflict("Results cannot be changed on a " + status + " evaluation.");
        }
        this.metrics = metrics;
        this.bias = bias;
        this.robustness = robustness;
        this.notes = notes;
        this.status = EvaluationStatus.COMPLETED;
        this.completedAt = Instant.now();
    }

    /** Option B: the background run produced its results. */
    public void completeAutomatedRun(Map<String, Object> metrics, Map<String, Object> bias,
                                     Map<String, Object> robustness, String notes) {
        requireRunning();
        this.metrics = metrics;
        this.bias = bias;
        this.robustness = robustness;
        this.notes = notes;
        this.errorMessage = null;
        this.status = EvaluationStatus.COMPLETED;
        this.completedAt = Instant.now();
    }

    /** Option B: the background run failed. The message must not contain test data or secrets. */
    public void failAutomatedRun(String safeMessage) {
        requireRunning();
        this.errorMessage = safeMessage;
        this.status = EvaluationStatus.FAILED;
        this.completedAt = Instant.now();
    }

    /** Option B: relaunch after FAILED. */
    public void restart(String uid) {
        if (mode != EvaluationMode.AUTOMATED || status != EvaluationStatus.FAILED) {
            throw conflict("Only a FAILED automated evaluation can be relaunched.");
        }
        this.status = EvaluationStatus.RUNNING;
        this.startedByUid = uid;
        this.startedAt = Instant.now();
        this.completedAt = null;
        this.errorMessage = null;
    }

    /** Freezes the results with the generated report. */
    public void finalizeWith(Map<String, Object> report) {
        if (status != EvaluationStatus.COMPLETED) {
            throw conflict("Only a COMPLETED evaluation can be finalized (current: " + status + ").");
        }
        this.report = report;
        this.status = EvaluationStatus.FINALIZED;
        this.finalizedAt = Instant.now();
    }

    /** PLANNED, RUNNING or COMPLETED: a dossier may have only one such evaluation at a time. */
    public boolean isOpen() {
        return status == EvaluationStatus.PLANNED || status == EvaluationStatus.RUNNING
                || status == EvaluationStatus.COMPLETED;
    }

    private void requireRunning() {
        if (status != EvaluationStatus.RUNNING) {
            throw conflict("The evaluation is not running (current: " + status + ").");
        }
    }

    private static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, "EVALUATION_STATE_INVALID", message);
    }

    @PostPersist
    @PostLoad
    void markNotNew() { this.newEntity = false; }

    @Override public UUID getId() { return id; }
    @Override public boolean isNew() { return newEntity; }

    public UUID getDossierId() { return dossierId; }
    public UUID getTestSetId() { return testSetId; }
    public EvaluationMode getMode() { return mode; }
    public EvaluationStatus getStatus() { return status; }
    public String getStartedByUid() { return startedByUid; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getFinalizedAt() { return finalizedAt; }
    public Map<String, Object> getMetrics() { return metrics; }
    public Map<String, Object> getBias() { return bias; }
    public Map<String, Object> getRobustness() { return robustness; }
    public Map<String, Object> getReport() { return report; }
    public String getNotes() { return notes; }
    public String getErrorMessage() { return errorMessage; }
}
