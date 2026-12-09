package com.g4.msmdpclinique.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;

/** The portal's {@code ConsentUpdateResponse}. */
public record ResearchConsentResponse(
        String ins,
        boolean granted,
        @JsonProperty("updated_at") Instant updatedAt,
        @JsonProperty("updated_by") String updatedBy) {
}
