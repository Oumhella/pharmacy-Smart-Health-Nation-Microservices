package com.g4.mscertificationdmia.api.dto;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.g4.mscertificationdmia.domain.SuspensionCase;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * M2 body, exactly as sent by S3 (contract v2.3 §10.2): snake_case, unknown fields refused (strict reader in the
 * controller). classe_risque may be null when S1 did not answer S3.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record IncidentNotification(
        @NotBlank @Size(max = 64) String incidentId,
        @NotBlank @Size(max = 64) String iaId,
        @Size(max = 20) String certificatId,
        @Pattern(regexp = "FAIBLE|MOYEN|ELEVE") String classeRisque,
        @NotBlank @Pattern(regexp = "GRAVE|CRITIQUE") String gravite,
        @Size(max = 64) String etablissementId,
        @NotNull Instant dateQualification,
        @Size(max = 4000) String resume) {

    public SuspensionCase.Incident toIncident() {
        return new SuspensionCase.Incident(incidentId.trim(), iaId.trim(), blankToNull(certificatId), classeRisque,
                gravite, blankToNull(etablissementId), dateQualification, blankToNull(resume));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
