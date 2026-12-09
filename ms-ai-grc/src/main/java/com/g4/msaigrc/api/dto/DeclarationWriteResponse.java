package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.AiSystemStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record DeclarationWriteResponse(
        UUID aiId,
        AiSystemStatus status,
        boolean complete,
        List<String> missingFields,
        Instant incompleteDeadline) {
    public DeclarationWriteResponse {
        missingFields = List.copyOf(missingFields);
    }
}
