package com.g3.msrecherche.dto.projet;

import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Dépôt (et modification) d'un projet de recherche par un chercheur.
 * <p>
 * Aucun champ « chercheur » ni « statut » : le chercheur vient du JWT et le statut initial est imposé
 * par le serveur (SOUMIS). Le périmètre structuré est validé par {@link PerimetreRecherche} : listes
 * fermées et formats de codes contrôlés, donc aucun champ libre côté critères.
 */
public record CreerProjetRequest(
        @NotBlank(message = "le titre est obligatoire")
        @Size(max = 255, message = "le titre ne doit pas dépasser 255 caractères")
        String titre,

        @NotBlank(message = "la description est obligatoire")
        String description,

        @Size(max = 2000, message = "l'objectif ne doit pas dépasser 2000 caractères")
        String objectif,

        @Size(max = 2000, message = "la justification du périmètre ne doit pas dépasser 2000 caractères")
        String perimetre,

        @NotNull(message = "le périmètre structuré est obligatoire")
        @Valid
        PerimetreRecherche perimetreStructure) {
}
