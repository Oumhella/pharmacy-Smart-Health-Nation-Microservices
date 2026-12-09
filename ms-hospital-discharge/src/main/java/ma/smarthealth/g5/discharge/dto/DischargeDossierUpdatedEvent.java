package ma.smarthealth.g5.discharge.dto;

import ma.smarthealth.g5.discharge.domain.DischargeStatus;
import ma.smarthealth.g5.discharge.domain.InvoiceStatus;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Provisional Kafka event payload (topic: discharge.dossier.updated)
 * prepared by G5/P4 for future consumption by G1 and G4.
 */
public record DischargeDossierUpdatedEvent(
    String eventId,
    String eventType,
    int schemaVersion,
    Instant occurredAt,
    DischargePayload discharge
) {
    public record DischargePayload(
        Long id,
        String patientIns,
        String encounterId,
        String hospitalId,
        DischargeStatus status,
        InvoicePayload invoice,
        Instant departureConfirmedAt
    ) {}

    public record InvoicePayload(
        String id,
        String number,
        String status,
        BigDecimal total,
        String currency
    ) {}
}
