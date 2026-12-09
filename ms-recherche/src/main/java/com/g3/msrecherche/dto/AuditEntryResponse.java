package com.g3.msrecherche.dto;

import java.time.Instant;

/** Entrée de journal exposée aux rôles autorisés. */
public record AuditEntryResponse(
        Long id,
        String actorId,
        String role,
        String action,
        String resource,
        String details,
        Instant timestamp) {
}
