package com.g3.msrecherche.dto.comite;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.g3.msrecherche.entity.TypeDecision;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Corps de PATCH /api/v1/recherche/projects/{id}/decision.
 * <p>
 * Exemple : {@code {"decision": "REFUSE", "commentaire": "Périmètre trop large"}}.
 * Le commentaire est obligatoire en cas de refus (motif communiqué au chercheur).
 * L'identité du membre du comité vient du JWT, jamais du corps de la requête.
 */
public record DecisionRequest(
        @NotNull(message = "est obligatoire (ACCEPTE ou REFUSE)")
        TypeDecision decision,

        @Size(max = 2000, message = "ne doit pas dépasser 2000 caractères")
        String commentaire) {

    /** Règle : un refus doit être motivé. Nom distinct de "commentaire" pour ne pas masquer ce champ JSON. */
    @JsonIgnore
    @AssertTrue(message = "le commentaire est obligatoire en cas de refus")
    public boolean isCommentaireFourniSiRefus() {
        return decision != TypeDecision.REFUSE || (commentaire != null && !commentaire.isBlank());
    }
}
