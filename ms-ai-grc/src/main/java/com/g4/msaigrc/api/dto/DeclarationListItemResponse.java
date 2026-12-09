package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.AiSystemStatus;

import java.time.Instant;
import java.util.UUID;

public record DeclarationListItemResponse(
        UUID aiId,
        String name,
        String version,
        String organization,
        boolean publicSector,
        AiSystemStatus status,
        Instant declaredAt,
        Instant submittedAt,
        Instant incompleteDeadline) {
}
