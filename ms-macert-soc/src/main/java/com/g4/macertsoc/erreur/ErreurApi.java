package com.g4.macertsoc.erreur;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/**
 * Corps d'erreur commun de S3 (§8.4), aligné sur celui de {@code ms-identite-ins} (G1) :
 * <pre>
 * {
 *   "status": 422,
 *   "error": "Unprocessable Entity",
 *   "code": "TRANSITION_INTERDITE",
 *   "message": "Seul un incident DECLARE peut être qualifié.",
 *   "path": "/api/v1/macert/incidents/INC-2026-0571/qualification",
 *   "timestamp": "2026-12-03T03:12:01Z",
 *   "correlation_id": "6f1c…",
 *   "details": []
 * }
 * </pre>
 * Toutes les clés sont toujours présentes ; {@code details} liste les champs invalides (400).
 */
public record ErreurApi(
        int status,
        String error,
        String code,
        String message,
        String path,
        Instant timestamp,
        @JsonProperty("correlation_id") String correlationId,
        List<DetailChamp> details) {

    /**
     * Un champ invalide ; {@code champ} reprend le nom JSON (snake_case) de la requête.
     * Sérialisé {@code field} comme chez G1, pour qu'un même front lise les deux services.
     */
    public record DetailChamp(@JsonProperty("field") String champ, String message) {
    }
}
