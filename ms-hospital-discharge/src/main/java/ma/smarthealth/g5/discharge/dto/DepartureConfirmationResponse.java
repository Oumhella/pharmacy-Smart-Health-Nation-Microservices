package ma.smarthealth.g5.discharge.dto;

import ma.smarthealth.g5.discharge.domain.DischargeStatus;

import java.time.Instant;

public record DepartureConfirmationResponse(
    Long dischargeId,
    DischargeStatus status,
    Instant departureConfirmedAt,
    String confirmedBy,
    boolean g4SyncConfirmed,
    String message,
    DischargeDossierUpdatedEvent kafkaEventPreview
) {}
