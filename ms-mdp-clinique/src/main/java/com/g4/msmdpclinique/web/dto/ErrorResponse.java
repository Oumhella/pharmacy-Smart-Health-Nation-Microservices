package com.g4.msmdpclinique.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/** The platform error envelope (conventions.md §5). */
public record ErrorResponse(
        int status,
        String error,
        String code,
        String message,
        String path,
        Instant timestamp,
        @JsonProperty("correlation_id") String correlationId,
        List<FieldErrorDetail> details) {

    public record FieldErrorDetail(String field, String message) {
    }
}
