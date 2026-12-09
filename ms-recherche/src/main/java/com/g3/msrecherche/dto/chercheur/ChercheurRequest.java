package com.g3.msrecherche.dto.chercheur;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Corps de la requête pour créer ou modifier le profil professionnel.
 * Pas de nom ni d'e-mail : lus dans le JWT, jamais stockés ici.
 */
public record ChercheurRequest(

        @NotBlank(message = "L'organisme est obligatoire.")
        @Size(max = 255)
        String organisme,

        @NotBlank(message = "La fonction est obligatoire.")
        @Size(max = 255)
        String fonction,

        @Size(max = 255)
        String specialite,

        @Size(max = 255)
        String diplome,

        /**
         * Format ORCID : 0000-0000-0000-0000 ou 0000-0000-0000-000X
         * Null ou vide accepté (champ optionnel).
         */
        @Pattern(
                regexp = "^$|^\\d{4}-\\d{4}-\\d{4}-\\d{3}[0-9X]$",
                message = "Format ORCID invalide. Exemple : 0000-0000-0000-0001"
        )
        @Size(max = 50)
        String orcid,

        /**
         * Format téléphone marocain : +212 6XX XXX XXX ou +212 7XX XXX XXX
         * Null ou vide accepté (champ optionnel).
         */
        @Pattern(
                regexp = "^$|^\\+212\\s[67]\\d{2}\\s\\d{3}\\s\\d{3}$",
                message = "Format invalide. Exemple : +212 612 345 678"
        )
        @Size(max = 30)
        String telephone,

        /** URL vers profil de publications (Google Scholar, ResearchGate, etc.). */
        @Pattern(
                regexp = "^$|^https?://.*",
                message = "Le lien doit commencer par http:// ou https://"
        )
        @Size(max = 500)
        String lienPublications
) {}
