package ma.smarthealth.g5.discharge.dto;

import java.time.Instant;

public record DischargeEventDto(
    Long id,
    String eventType,
    String actorId,
    String details,
    Instant createdAt
) {}
