package com.g4.mscertificationdmia.evaluation;

import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.config.S2Properties;
import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.Evaluation;
import com.g4.mscertificationdmia.domain.EvaluationStatus;
import com.g4.mscertificationdmia.domain.TestSet;
import com.g4.mscertificationdmia.persistence.DossierRepository;
import com.g4.mscertificationdmia.persistence.EvaluationRepository;
import com.g4.mscertificationdmia.persistence.TestSetRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Option B (spec 4.2): runs an AUTOMATED evaluation in the background. Reads the sealed test set, samples a random
 * subset (limits leakage, spec 10.3), sends the records in batches to the researcher's endpoint, then repeats the
 * run on perturbed inputs for robustness. Results are stored as COMPLETED; the evaluator reviews and finalizes.
 * No user token is involved, so no call is made to S1 or S3 from here.
 */
@Component
public class EvaluationRunner {

    private static final Logger log = LoggerFactory.getLogger(EvaluationRunner.class);
    static final String API_KEY_FIELD = "apiKeyCiphertext";

    private final EvaluationRepository evaluations;
    private final DossierRepository dossiers;
    private final TestSetRepository testSets;
    private final TestSetReader reader;
    private final PredictionClient client;
    private final PredictionUrlGuard guard;
    private final ApiKeyCipher cipher;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final TaskExecutor executor;
    private final S2Properties.Prediction props;

    public EvaluationRunner(EvaluationRepository evaluations, DossierRepository dossiers, TestSetRepository testSets,
                            TestSetReader reader, PredictionClient client, PredictionUrlGuard guard,
                            ApiKeyCipher cipher, AuditService audit, TransactionTemplate tx,
                            @Qualifier("evaluationExecutor") TaskExecutor executor,
                            S2Properties.Evaluation evaluationProps) {
        this.evaluations = evaluations;
        this.dossiers = dossiers;
        this.testSets = testSets;
        this.reader = reader;
        this.client = client;
        this.guard = guard;
        this.cipher = cipher;
        this.audit = audit;
        this.tx = tx;
        this.executor = executor;
        this.props = evaluationProps.prediction();
    }

    /** Queues the run on the bounded executor. Call it after the evaluation row is committed. */
    public void submit(UUID evaluationId) {
        executor.execute(() -> run(evaluationId));
    }

    /** Runs synchronously (the executor calls this; tests may too). */
    public void run(UUID evaluationId) {
        try {
            Map<String, Map<String, Object>> results = execute(evaluationId);
            tx.executeWithoutResult(s -> {
                Evaluation e = evaluations.findByIdForUpdate(evaluationId).orElseThrow();
                if (e.getStatus() != EvaluationStatus.RUNNING) return;
                e.completeAutomatedRun(results.get("metrics"), results.get("bias"), results.get("robustness"),
                        (String) results.get("info").get("notes"));
                audit.recordSystem(AuditAction.EVALUATION_RUN_COMPLETED, "EVALUATION", evaluationId,
                        Map.of("dossierId", e.getDossierId().toString(),
                                "records", results.get("info").get("records")));
            });
        } catch (EvaluationRunException e) {
            fail(evaluationId, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Automated evaluation {} failed unexpectedly: {}", evaluationId, e.getClass().getSimpleName());
            fail(evaluationId, "Unexpected error during the automated evaluation.");
        }
    }

    private Map<String, Map<String, Object>> execute(UUID evaluationId) {
        record Context(Evaluation evaluation, CertificationDossier dossier, TestSet testSet) {}
        Context ctx = tx.execute(s -> {
            Evaluation e = evaluations.findById(evaluationId).orElseThrow();
            return new Context(e, dossiers.findById(e.getDossierId()).orElseThrow(),
                    testSets.findById(e.getTestSetId()).orElseThrow());
        });
        if (ctx.evaluation().getStatus() != EvaluationStatus.RUNNING) {
            throw new EvaluationRunException("The evaluation is no longer running.");
        }
        CertificationDossier dossier = ctx.dossier();
        if (dossier.getPredictionEndpointUrl() == null) {
            throw new EvaluationRunException("No prediction endpoint is registered for this dossier.");
        }
        URI endpoint;
        try {
            endpoint = guard.validate(dossier.getPredictionEndpointUrl());   // DNS may have changed since registration
        } catch (RuntimeException e) {
            throw new EvaluationRunException("The prediction endpoint is not allowed: " + e.getMessage());
        }
        String apiKey = apiKey(dossier);

        List<TestSetReader.Row> rows = new ArrayList<>(reader.read(ctx.testSet()));
        if (rows.isEmpty()) throw new EvaluationRunException("The test set has no records.");
        Random random = new Random(evaluationId.getMostSignificantBits() ^ System.nanoTime());
        Collections.shuffle(rows, random);
        List<TestSetReader.Row> sample = rows.subList(0, Math.min(rows.size(), Math.max(1, props.sampleSize())));

        Instant deadline = Instant.now().plusSeconds(props.maxRunMinutes() * 60L);
        List<MetricsCalculator.Outcome> clean = predictAll(endpoint, apiKey, sample, false, random, deadline);
        List<MetricsCalculator.Outcome> perturbed = predictAll(endpoint, apiKey, sample, true, random, deadline);

        Map<String, Map<String, Object>> results = new LinkedHashMap<>();
        results.put("metrics", MetricsCalculator.performance(clean));
        results.put("bias", MetricsCalculator.bias(clean, ctx.testSet().getSubgroupAttributes()));
        results.put("robustness", MetricsCalculator.robustness(clean, perturbed, "gaussian_noise"));
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("records", sample.size());
        info.put("notes", "Automated run on test set '" + ctx.testSet().getName() + "': random sample of "
                + sample.size() + " of " + rows.size() + " records; robustness with gaussian noise ("
                + (int) Math.round(props.noiseRatio() * 100) + "% of each numeric feature).");
        results.put("info", info);
        return results;
    }

    private List<MetricsCalculator.Outcome> predictAll(URI endpoint, String apiKey, List<TestSetReader.Row> rows,
                                                       boolean perturb, Random random, Instant deadline) {
        List<MetricsCalculator.Outcome> outcomes = new ArrayList<>(rows.size());
        int batchSize = Math.max(1, props.batchSize());
        for (int from = 0; from < rows.size(); from += batchSize) {
            if (Instant.now().isAfter(deadline)) {
                throw new EvaluationRunException("The run exceeded " + props.maxRunMinutes() + " minutes.");
            }
            List<TestSetReader.Row> slice = rows.subList(from, Math.min(rows.size(), from + batchSize));
            List<PredictionClient.Record> batch = slice.stream()
                    .map(r -> new PredictionClient.Record(r.id(), perturb ? perturb(r.features(), random) : r.features()))
                    .toList();
            Map<String, String> predicted = client.predict(endpoint, apiKey, batch);
            for (TestSetReader.Row r : slice) {
                outcomes.add(new MetricsCalculator.Outcome(r.label(), predicted.get(r.id()), r.features()));
            }
        }
        return outcomes;
    }

    /** Gaussian noise on numeric features (sd = noiseRatio x |value|); text features are unchanged. */
    Map<String, Object> perturb(Map<String, Object> features, Random random) {
        Map<String, Object> copy = new LinkedHashMap<>();
        features.forEach((k, v) -> {
            if (v instanceof Number n) {
                double x = n.doubleValue();
                copy.put(k, x + random.nextGaussian() * props.noiseRatio() * Math.max(Math.abs(x), 1e-9));
            } else {
                copy.put(k, v);
            }
        });
        return copy;
    }

    private String apiKey(CertificationDossier dossier) {
        Map<String, Object> meta = dossier.getPredictionEndpointMeta();
        Object encrypted = meta == null ? null : meta.get(API_KEY_FIELD);
        return encrypted == null ? null : cipher.decrypt(encrypted.toString());
    }

    private void fail(UUID evaluationId, String safeMessage) {
        tx.executeWithoutResult(s -> evaluations.findByIdForUpdate(evaluationId).ifPresent(e -> {
            if (e.getStatus() != EvaluationStatus.RUNNING) return;
            e.failAutomatedRun(safeMessage);
            audit.recordSystem(AuditAction.EVALUATION_RUN_FAILED, "EVALUATION", evaluationId,
                    Map.of("dossierId", e.getDossierId().toString(), "reason", safeMessage));
        }));
    }

    /** After a restart nothing is still running: orphan RUNNING evaluations are marked FAILED (can be relaunched). */
    @EventListener(ApplicationReadyEvent.class)
    public void failOrphanRuns() {
        try {
            List<UUID> orphans = tx.execute(s -> evaluations.findByStatus(EvaluationStatus.RUNNING).stream()
                    .map(Evaluation::getId).toList());
            if (orphans != null) orphans.forEach(id -> fail(id, "The service restarted during the run; relaunch it."));
        } catch (RuntimeException e) {
            log.warn("Could not check for interrupted evaluations at startup: {}", e.getClass().getSimpleName());
        }
    }
}
