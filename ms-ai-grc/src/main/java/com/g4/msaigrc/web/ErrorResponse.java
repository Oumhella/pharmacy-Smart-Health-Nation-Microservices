package com.g4.msaigrc.web;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

public record ErrorResponse(int status, String error, String code, String message, String path,
                            Instant timestamp, @JsonProperty("correlation_id") String correlationId,
                            List<Object> details) {
    public ErrorResponse {
        details = details == null ? List.of() : List.copyOf(details);
    }
}
