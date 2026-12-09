package com.g4.macertsoc.persistance;

import java.time.Instant;

/**
 * Ligne d'accès issue d'un {@code AuditEvent} FHIR de S4 (§9.4, §10.3) :
 * aucun contenu médical, uniquement la référence technique du dossier.
 */
public record AccesM4(
        Instant date,
        String action,
        String dossierRef,
        String etablissementId,
        String ip) {
}

