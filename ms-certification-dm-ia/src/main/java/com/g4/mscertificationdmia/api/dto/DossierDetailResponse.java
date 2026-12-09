package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.audit.AuditEvent;
import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.service.DossierService.DossierDetail;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Dossier with its documents, complement requests, state timeline and committee decisions (step 2.2). */
public record DossierDetailResponse(
        UUID id, String type, String status, String aiId, String aiVersion, String riskClass,
        String aiName, String organization, boolean publicSector, boolean certificationRequired,
        Instant openedAt, Instant submittedAt, Instant closedAt, Instant updatedAt,
        String assignedEvaluatorUid, int complementRound, long version,
        UUID previousDossierId, String predictionEndpointUrl,
        List<DocumentResponse> documents, List<ComplementRequestResponse> complementRequests,
        List<HistoryEntry> history, List<DecisionResponse> decisions) {

    /** Only time, action and states leave the audit journal: never actor uids or other details. */
    public record HistoryEntry(Instant at, String action, String from, String to) {
        static HistoryEntry of(AuditEvent e) {
            Map<String, Object> details = e.getDetails();
            return new HistoryEntry(e.getOccurredAt(), e.getAction(), text(details, "from"), text(details, "to"));
        }

        private static String text(Map<String, Object> details, String key) {
            Object value = details == null ? null : details.get(key);
            return value == null ? null : value.toString();
        }
    }

    public static DossierDetailResponse of(DossierDetail detail, boolean staff) {
        CertificationDossier d = detail.dossier();
        return new DossierDetailResponse(d.getId(), d.getType().name(), d.getStatus().name(), d.getAiId(),
                d.getAiVersion(), d.getRiskClassSnapshot().name(), d.getAiNameSnapshot(),
                d.getOrganizationSnapshot(), d.isPublicSector(), d.isCertificationRequired(),
                d.getOpenedAt(), d.getSubmittedAt(), d.getClosedAt(), d.getUpdatedAt(),
                staff ? d.getAssignedEvaluatorUid() : null, d.getComplementRound(), d.getVersion(),
                d.getPreviousDossierId(), d.getPredictionEndpointUrl(),
                detail.documents().stream().map(DocumentResponse::from).toList(),
                detail.complementRequests().stream().map(ComplementRequestResponse::from).toList(),
                detail.history().stream().map(HistoryEntry::of).toList(),
                detail.decisions().stream().map(dec -> DecisionResponse.of(dec, staff)).toList());
    }
}
