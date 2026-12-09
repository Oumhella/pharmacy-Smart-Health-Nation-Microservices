package com.g4.macertsoc.integration;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.g4.macertsoc.incident.ClasseRisqueIa;

import java.util.Optional;

/**
 * Lecture du registre des IA médicales auprès de S1 ({@code ms-ai-grc}, §10.4, T6, T16).
 * Appel non bloquant : retourne {@link Optional#empty()} si l'IA est inconnue ou si S1 ne répond pas.
 */
public interface ClientRegistreIaS1 {

    Optional<InfoIaS1> lireIa(String iaId);

    /** Ce que S3 retient de {@code GET {S1}/api/v1/ai-grc/ai-systems/{aiId}} (§10.4). */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record InfoIaS1(
            String iaId,
            String nom,
            String version,
            ClasseRisqueIa classeRisque,
            String statutRegistre) {
    }
}
