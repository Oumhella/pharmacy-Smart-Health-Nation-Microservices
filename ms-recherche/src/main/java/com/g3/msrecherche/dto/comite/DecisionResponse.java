package com.g3.msrecherche.dto.comite;

import com.g3.msrecherche.entity.TypeDecision;

import java.time.Instant;

/** Décision enregistrée par un membre du comité. */
public record DecisionResponse(
        Long id,
        Long projetId,
        TypeDecision decision,
        String commentaire,
        String membreComiteId,
        Instant dateDecision) {
}
