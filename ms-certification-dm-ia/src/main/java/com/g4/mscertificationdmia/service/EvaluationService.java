package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.DossierStateException;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.domain.DossierType;
import com.g4.mscertificationdmia.domain.Evaluation;
import com.g4.mscertificationdmia.domain.EvaluationMode;
import com.g4.mscertificationdmia.domain.EvaluationStatus;
import com.g4.mscertificationdmia.domain.RiskClass;
import com.g4.mscertificationdmia.domain.TestSet;
import com.g4.mscertificationdmia.evaluation.ApiKeyCipher;
import com.g4.mscertificationdmia.evaluation.EvaluationRunner;
import com.g4.mscertificationdmia.evaluation.PredictionUrlGuard;
import com.g4.mscertificationdmia.evaluation.ThresholdService;
import com.g4.mscertificationdmia.integration.S1AiSystem;
import com.g4.mscertificationdmia.integration.S1Client;
import com.g4.mscertificationdmia.persistence.DossierRepository;
import com.g4.mscertificationdmia.persistence.EvaluationRepository;
import com.g4.mscertificationdmia.persistence.TestSetRepository;
import com.g4.mscertificationdmia.security.CurrentUser;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Evaluation on sealed test sets (spec 4.2, tasks 2.1 and 2.5).
 * Option A: create (PLANNED) -> enter results (COMPLETED) -> finalize (FINALIZED, dossier EVALUATED).
 * Option B: create (RUNNING, background run) -> COMPLETED | FAILED (retry) -> finalize.
 */
@Service
public class EvaluationService {

    /** An evaluation with the threshold checks of its dossier's risk class (indicators only). */
    public record EvaluationView(Evaluation evaluation, RiskClass riskClass, List<ThresholdService.Check> checks) {}

    public record PredictionEndpointView(UUID dossierId, String url, boolean apiKeyConfigured, Instant registeredAt) {}

    private static final EnumSet<EvaluationStatus> OPEN =
            EnumSet.of(EvaluationStatus.PLANNED, EvaluationStatus.RUNNING, EvaluationStatus.COMPLETED);

    private final DossierRepository dossiers;
    private final EvaluationRepository evaluations;
    private final TestSetRepository testSets;
    private final S1Client s1;
    private final ThresholdService thresholds;
    private final EvaluationRunner runner;
    private final PredictionUrlGuard urlGuard;
    private final ApiKeyCipher cipher;
    private final AuditService audit;
    private final TransactionTemplate tx;

    public EvaluationService(DossierRepository dossiers, EvaluationRepository evaluations, TestSetRepository testSets,
                             S1Client s1, ThresholdService thresholds, EvaluationRunner runner,
                             PredictionUrlGuard urlGuard, ApiKeyCipher cipher, AuditService audit,
                             TransactionTemplate tx) {
        this.dossiers = dossiers;
        this.evaluations = evaluations;
        this.testSets = testSets;
        this.s1 = s1;
        this.thresholds = thresholds;
        this.runner = runner;
        this.urlGuard = urlGuard;
        this.cipher = cipher;
        this.audit = audit;
        this.tx = tx;
    }

    // ---------------------------------------------------------------- create

    /**
     * 201 PLANNED (manual) or 202 RUNNING (automated). 404 unknown dossier or test set, 409 dossier not
     * IN_EVALUATION / evaluation already open / AI no longer registered, 422 retired test set or missing
     * prediction endpoint, 503 S1 unavailable (re-certification re-read).
     */
    public Evaluation create(UUID dossierId, EvaluationMode mode, UUID testSetId, CurrentUser user, String bearer) {
        CertificationDossier current = dossiers.findById(dossierId).orElseThrow(EvaluationService::notFound);
        requireInEvaluation(current);

        // Re-certification dossiers have no claim step: M1 re-read here, with the evaluator's own token (spec 8.1).
        S1AiSystem ai = null;
        RiskClass riskClass = null;
        if (current.getType() == DossierType.RECERTIFICATION) {
            ai = s1.get(current.getAiId(), bearer);
            if (!ai.isRegistered()) {
                throw new ApiException(HttpStatus.CONFLICT, "AI_NOT_REGISTERED", "The AI is no longer registered in S1.");
            }
            riskClass = usableRiskClass(ai);
        }
        S1AiSystem s1Read = ai;
        RiskClass s1Class = riskClass;

        Evaluation created = tx.execute(s -> {
            CertificationDossier dossier = dossiers.findByIdForUpdate(dossierId).orElseThrow(EvaluationService::notFound);
            requireInEvaluation(dossier);
            TestSet testSet = testSets.findById(testSetId).orElseThrow(EvaluationService::notFound);
            if (testSet.isRetired()) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "TEST_SET_RETIRED",
                        "This test set is retired and can no longer be used.");
            }
            if (evaluations.existsByDossierIdAndStatusIn(dossierId, OPEN)) {
                throw new ApiException(HttpStatus.CONFLICT, "EVALUATION_IN_PROGRESS",
                        "An evaluation of this dossier is already planned, running or awaiting finalization.");
            }
            if (mode == EvaluationMode.AUTOMATED && dossier.getPredictionEndpointUrl() == null) {
                throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PREDICTION_ENDPOINT_MISSING",
                        "The researcher has not registered a prediction endpoint for this dossier.");
            }
            if (s1Read != null) dossier.refreshSnapshot(s1Read, s1Class);

            Evaluation evaluation = evaluations.save(Evaluation.create(dossierId, testSetId, mode, user.uid()));
            audit.record(AuditAction.EVALUATION_CREATED, "EVALUATION", evaluation.getId(), Map.of(
                    "dossierId", dossierId.toString(), "mode", mode.name(), "testSetId", testSetId.toString()));
            audit.record(AuditAction.TEST_SET_USED, "TEST_SET", testSetId, Map.of(
                    "evaluationId", evaluation.getId().toString(), "dossierId", dossierId.toString()));
            if (mode == EvaluationMode.AUTOMATED) {
                audit.record(AuditAction.EVALUATION_RUN_STARTED, "EVALUATION", evaluation.getId(),
                        Map.of("dossierId", dossierId.toString()));
                startAfterCommit(evaluation.getId());
            }
            return evaluation;
        });
        return created;
    }

    // ---------------------------------------------------------------- option A

    @Transactional
    public EvaluationView enterResults(UUID evaluationId, Map<String, Object> metrics, Map<String, Object> bias,
                                       Map<String, Object> robustness, String notes) {
        Evaluation evaluation = evaluations.findByIdForUpdate(evaluationId).orElseThrow(EvaluationService::notFound);
        CertificationDossier dossier = dossiers.findById(evaluation.getDossierId()).orElseThrow(EvaluationService::notFound);
        requireInEvaluation(dossier);
        evaluation.enterManualResults(metrics, bias, robustness, notes == null || notes.isBlank() ? null : notes.trim());
        audit.record(AuditAction.EVALUATION_RESULTS_ENTERED, "EVALUATION", evaluationId,
                Map.of("dossierId", dossier.getId().toString()));
        return view(evaluation, dossier);
    }

    // ---------------------------------------------------------------- finalize

    /** Freezes the results, builds the JSON report and moves the dossier IN_EVALUATION -> EVALUATED. */
    @Transactional
    public EvaluationView finalizeEvaluation(UUID evaluationId, CurrentUser user) {
        Evaluation evaluation = evaluations.findByIdForUpdate(evaluationId).orElseThrow(EvaluationService::notFound);
        CertificationDossier dossier = dossiers.findByIdForUpdate(evaluation.getDossierId())
                .orElseThrow(EvaluationService::notFound);
        requireInEvaluation(dossier);
        TestSet testSet = testSets.findById(evaluation.getTestSetId()).orElseThrow(EvaluationService::notFound);

        List<ThresholdService.Check> checks = thresholds.check(dossier.getRiskClassSnapshot(),
                evaluation.getMetrics(), evaluation.getBias(), evaluation.getRobustness());
        evaluation.finalizeWith(report(evaluation, dossier, testSet, checks, user));
        DossierStatus from = dossier.getStatus();
        dossier.transitionTo(DossierStatus.EVALUATED);

        audit.record(AuditAction.EVALUATION_FINALIZED, "DOSSIER", dossier.getId(), Map.of(
                "from", from.name(), "to", DossierStatus.EVALUATED.name(),
                "evaluationId", evaluationId.toString(),
                "allThresholdsMet", checks.stream().allMatch(ThresholdService.Check::passed)));
        return new EvaluationView(evaluation, dossier.getRiskClassSnapshot(), checks);
    }

    // ---------------------------------------------------------------- option B

    /** FAILED -> RUNNING, relaunched in the background (202). */
    public Evaluation retry(UUID evaluationId, CurrentUser user) {
        return tx.execute(s -> {
            Evaluation evaluation = evaluations.findByIdForUpdate(evaluationId).orElseThrow(EvaluationService::notFound);
            CertificationDossier dossier = dossiers.findById(evaluation.getDossierId())
                    .orElseThrow(EvaluationService::notFound);
            requireInEvaluation(dossier);
            evaluation.restart(user.uid());
            audit.record(AuditAction.EVALUATION_RUN_STARTED, "EVALUATION", evaluationId,
                    Map.of("dossierId", dossier.getId().toString(), "retry", true));
            startAfterCommit(evaluationId);
            return evaluation;
        });
    }

    /** The owner registers (or replaces) the prediction endpoint. The API key is stored encrypted, never returned. */
    @Transactional
    public PredictionEndpointView registerPredictionEndpoint(UUID dossierId, String url, String apiKey,
                                                             CurrentUser user) {
        CertificationDossier dossier = dossiers.findByIdForUpdate(dossierId).orElseThrow(EvaluationService::notFound);
        user.requireOwner(dossier.getOwnerUid());
        URI uri = urlGuard.validate(url);

        Instant now = Instant.now();
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("registeredAt", now.toString());
        meta.put("registeredBy", user.uid());
        boolean withKey = apiKey != null && !apiKey.isBlank();
        if (withKey) meta.put("apiKeyCiphertext", cipher.encrypt(apiKey.trim()));
        dossier.registerPredictionEndpoint(uri.toString(), meta);

        audit.record(AuditAction.PREDICTION_ENDPOINT_REGISTERED, "DOSSIER", dossierId,
                Map.of("host", uri.getHost(), "apiKeyConfigured", withKey));
        return new PredictionEndpointView(dossierId, uri.toString(), withKey, now);
    }

    // ---------------------------------------------------------------- reads

    @Transactional(readOnly = true)
    public EvaluationView get(UUID evaluationId) {
        Evaluation evaluation = evaluations.findById(evaluationId).orElseThrow(EvaluationService::notFound);
        CertificationDossier dossier = dossiers.findById(evaluation.getDossierId()).orElseThrow(EvaluationService::notFound);
        return view(evaluation, dossier);
    }

    @Transactional(readOnly = true)
    public List<EvaluationView> listForDossier(UUID dossierId) {
        CertificationDossier dossier = dossiers.findById(dossierId).orElseThrow(EvaluationService::notFound);
        return evaluations.findByDossierIdOrderByStartedAtDesc(dossierId).stream().map(e -> view(e, dossier)).toList();
    }

    /** The frozen report; 404 until the evaluation is finalized. */
    @Transactional(readOnly = true)
    public Map<String, Object> report(UUID evaluationId) {
        Evaluation evaluation = evaluations.findById(evaluationId).orElseThrow(EvaluationService::notFound);
        if (evaluation.getStatus() != EvaluationStatus.FINALIZED || evaluation.getReport() == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "REPORT_NOT_AVAILABLE",
                    "The report is available once the evaluation is finalized.");
        }
        return evaluation.getReport();
    }

    // ---------------------------------------------------------------- helpers

    private EvaluationView view(Evaluation evaluation, CertificationDossier dossier) {
        List<ThresholdService.Check> checks = evaluation.getMetrics() == null ? List.of()
                : thresholds.check(dossier.getRiskClassSnapshot(), evaluation.getMetrics(), evaluation.getBias(),
                evaluation.getRobustness());
        return new EvaluationView(evaluation, dossier.getRiskClassSnapshot(), checks);
    }

    private static Map<String, Object> report(Evaluation e, CertificationDossier d, TestSet ts,
                                              List<ThresholdService.Check> checks, CurrentUser user) {
        Map<String, Object> testSet = new LinkedHashMap<>();
        testSet.put("id", ts.getId().toString());
        testSet.put("name", ts.getName());
        testSet.put("taskType", ts.getTaskType());
        testSet.put("recordCount", ts.getRecordCount());
        testSet.put("sha256", ts.getSha256());

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("evaluationId", e.getId().toString());
        r.put("dossierId", d.getId().toString());
        r.put("dossierType", d.getType().name());
        r.put("aiId", d.getAiId());
        r.put("aiName", d.getAiNameSnapshot());
        r.put("aiVersion", d.getAiVersion());
        r.put("organization", d.getOrganizationSnapshot());
        r.put("riskClass", d.getRiskClassSnapshot().name());
        r.put("mode", e.getMode().name());
        r.put("testSet", testSet);
        r.put("metrics", e.getMetrics());
        r.put("bias", e.getBias());
        r.put("robustness", e.getRobustness());
        if (e.getNotes() != null) r.put("notes", e.getNotes());
        r.put("thresholdChecks", ThresholdService.asMaps(checks));
        r.put("allThresholdsMet", checks.stream().allMatch(ThresholdService.Check::passed));
        r.put("startedAt", e.getStartedAt().toString());
        r.put("completedAt", e.getCompletedAt() == null ? null : e.getCompletedAt().toString());
        r.put("finalizedBy", user.uid());
        r.put("finalizedAt", Instant.now().toString());
        r.put("note", "Indicators are advisory: the decision belongs to the certification committee.");
        return r;
    }

    private void startAfterCommit(UUID evaluationId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    runner.submit(evaluationId);
                }
            });
        } else {
            runner.submit(evaluationId);
        }
    }

    private static void requireInEvaluation(CertificationDossier dossier) {
        if (dossier.getStatus() != DossierStatus.IN_EVALUATION) {
            throw new DossierStateException("The dossier must be IN_EVALUATION (current: " + dossier.getStatus() + ").");
        }
    }

    static RiskClass usableRiskClass(S1AiSystem ai) {
        try {
            if (ai.riskClass() == null || ai.name() == null || ai.organization() == null) throw new IllegalArgumentException();
            return RiskClass.valueOf(ai.riskClass());
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "S1_UNAVAILABLE",
                    "The AI registry (S1) returned incomplete data.");
        }
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found.");
    }
}
