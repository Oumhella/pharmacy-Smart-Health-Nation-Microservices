package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.CertificationDossier;

import java.time.Instant;
import java.util.UUID;

public record DossierSummaryResponse(
        UUID id, String type, String status, String aiId, String aiName, String organization,
        String riskClass, Instant openedAt, Instant submittedAt, Instant updatedAt,
        String assignedEvaluatorUid) {

    public static DossierSummaryResponse forResearcher(CertificationDossier d) {
        return of(d, null);
    }

    public static DossierSummaryResponse forStaff(CertificationDossier d) {
        return of(d, d.getAssignedEvaluatorUid());
    }

    private static DossierSummaryResponse of(CertificationDossier d, String evaluator) {
        return new DossierSummaryResponse(d.getId(), d.getType().name(), d.getStatus().name(), d.getAiId(),
                d.getAiNameSnapshot(), d.getOrganizationSnapshot(), d.getRiskClassSnapshot().name(),
                d.getOpenedAt(), d.getSubmittedAt(), d.getUpdatedAt(), evaluator);
    }
}
