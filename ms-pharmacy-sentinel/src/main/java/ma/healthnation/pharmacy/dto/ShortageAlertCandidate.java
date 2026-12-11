package ma.healthnation.pharmacy.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

/** Sanitized, region-level shortage candidate for the Citizen Layer to review and localize. */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record ShortageAlertCandidate(
        UUID alertId,
        String type,
        String regionCode,
        String medicationSystem,
        String medicationCode,
        String medicationName,
        LocalDate periodStart,
        LocalDate periodEnd,
        Instant detectedAt) {
}
