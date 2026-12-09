package com.g4.macertsoc.integration;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.g4.macertsoc.incident.ClasseRisqueIa;
import com.g4.macertsoc.incident.Gravite;

import java.time.Instant;

/**
 * Notification M2 de S3 vers S2 ({@code ms-certification-dm-ia}, §10.2, T6, T18).
 */
public interface ClientCertificationS2 {

    AccuseM2 envoyerIncident(DemandeM2 demande);

    /** Corps JSON envoyé à {@code POST {S2}/api/v1/certification/incidents} (§10.2). */
    record DemandeM2(
            String incidentId,
            String iaId,
            String certificatId,
            ClasseRisqueIa classeRisque,
            Gravite gravite,
            String etablissementId,
            Instant dateQualification,
            String resume) {
    }

    /** Réponse 202 attendue de S2 (§10.2). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record AccuseM2(String referenceS2) {
    }
}
