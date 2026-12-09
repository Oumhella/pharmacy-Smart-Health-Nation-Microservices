package com.g3.msrecherche.dto.extraction;

import com.g3.msrecherche.dto.perimetre.Domaine;
import jakarta.validation.constraints.NotNull;

/**
 * Demande d'extraction : uniquement le domaine voulu. Le périmètre n'est jamais envoyé par le client,
 * c'est celui validé par le comité qui s'applique.
 * Exemple : {@code {"domaine": "CONDITION"}}.
 */
public record ExtractionRequest(@NotNull Domaine domaine) {
}
