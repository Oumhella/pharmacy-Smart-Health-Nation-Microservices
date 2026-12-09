package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.ComplementRequest;

import java.time.Instant;
import java.util.UUID;

public record ComplementRequestResponse(
        UUID id,
        UUID dossierId,
        String message,
        int round,
        Instant requestedAt,
        Instant dueAt,
        Instant answeredAt) {

    public static ComplementRequestResponse from(ComplementRequest c) {
        return new ComplementRequestResponse(
                c.getId(),
                c.getDossierId(),
                c.getMessage(),
                c.getRound(),
                c.getRequestedAt(),
                c.getDueAt(),
                c.getAnsweredAt());
    }
}
