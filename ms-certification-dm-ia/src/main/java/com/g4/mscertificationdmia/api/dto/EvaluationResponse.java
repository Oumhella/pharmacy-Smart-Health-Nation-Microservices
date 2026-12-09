package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.evaluation.ThresholdService;
import com.g4.mscertificationdmia.service.EvaluationService.EvaluationView;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Evaluation status and results, with the threshold indicators of the dossier's risk class. Never test-set content. */
public record EvaluationResponse(
        UUID id, UUID dossierId, UUID testSetId, String mode, String status, String riskClass,
        Instant startedAt, Instant completedAt, Instant finalizedAt,
        Map<String, Object> metrics, Map<String, Object> bias, Map<String, Object> robustness,
        String notes, String errorMessage, List<ThresholdService.Check> thresholdChecks, Boolean allThresholdsMet) {

    public static EvaluationResponse from(EvaluationView v) {
        var e = v.evaluation();
        boolean hasChecks = !v.checks().isEmpty();
        return new EvaluationResponse(e.getId(), e.getDossierId(), e.getTestSetId(), e.getMode().name(),
                e.getStatus().name(), v.riskClass() == null ? null : v.riskClass().name(),
                e.getStartedAt(), e.getCompletedAt(), e.getFinalizedAt(),
                e.getMetrics(), e.getBias(), e.getRobustness(), e.getNotes(), e.getErrorMessage(),
                hasChecks ? v.checks() : null,
                hasChecks ? v.checks().stream().allMatch(ThresholdService.Check::passed) : null);
    }
}
