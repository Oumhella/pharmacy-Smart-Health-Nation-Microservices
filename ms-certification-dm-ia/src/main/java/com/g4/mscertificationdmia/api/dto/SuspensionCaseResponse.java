package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.RegistryEntry;
import com.g4.mscertificationdmia.domain.S3DecisionOutbox;
import com.g4.mscertificationdmia.domain.SuspensionCase;
import com.g4.mscertificationdmia.service.SuspensionService.CaseView;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A suspension case with the incident summary, the registry entry and the state of the deliveries to S3. */
public record SuspensionCaseResponse(
        UUID id, String referenceS2, String status, String incidentId, String aiId, String certificateNumber,
        String severity, String summary, String establishmentId, String riskClassFromS3, Instant qualifiedAt,
        Instant receivedAt, String receivedFrom, boolean alreadySuspended, Instant resolvedAt, String resolvedBy,
        UUID decisionId, String registryStatus, List<Delivery> s3Deliveries) {

    public record Delivery(String decision, String status, int attempts, Instant nextAttemptAt, String lastError,
                           Instant acknowledgedAt) {
        static Delivery from(S3DecisionOutbox o) {
            return new Delivery(o.getDecision().name(), o.getStatus().name(), o.getAttempts(),
                    o.getStatus().name().equals("EN_ATTENTE") ? o.getNextAttemptAt() : null,
                    o.getLastError(), o.getAcknowledgedAt());
        }
    }

    public static SuspensionCaseResponse summary(SuspensionCase c) {
        return of(c, null, null);
    }

    public static SuspensionCaseResponse from(CaseView v) {
        return of(v.suspensionCase(), v.entry(), v.deliveries());
    }

    private static SuspensionCaseResponse of(SuspensionCase c, RegistryEntry entry, List<S3DecisionOutbox> deliveries) {
        return new SuspensionCaseResponse(c.getId(), c.getReferenceS2(), c.getStatus().name(), c.getIncidentId(),
                c.getAiId(), entry == null ? c.getCertificateId() : entry.getCertificateNumber(), c.getSeverity(),
                c.getSummary(), c.getEstablishmentId(), c.getRiskClassS3(), c.getOccurredAt(), c.getReceivedAt(),
                c.getReceivedFrom(), c.isAlreadySuspended(), c.getResolvedAt(), c.getResolvedByUid(),
                c.getDecisionId(), entry == null ? null : entry.getStatus().name(),
                deliveries == null ? null : deliveries.stream().map(Delivery::from).toList());
    }
}
