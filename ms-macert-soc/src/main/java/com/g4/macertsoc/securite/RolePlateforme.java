package com.g4.macertsoc.securite;

import java.util.Optional;

/**
 * Rôles de la claim {@code roles} des jetons émis par {@code ms-identite-ins} (G1).
 * S3 n'en utilise que trois (§5) ; les autres sont reconnus mais n'ouvrent aucun droit dans S3,
 * sauf si le compte est enregistré comme référent (D8).
 */
public enum RolePlateforme {
    PATIENT,
    MEDECIN,
    RECEPTIONNISTE,
    PHARMACIEN,
    CHERCHEUR,
    COMITE_RECHERCHE,
    MEMBRE_COMITE_CERT,
    AGENT_AGENCE,
    DECLARANT_HOPITAL,
    ANALYSTE_CERT,
    AGENT_AMO,
    ADMIN_PHARMACIE,
    ANALYSTE_FRAUDE,
    SUPER_ADMIN;

    public static Optional<RolePlateforme> lire(String valeur) {
        if (valeur == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(valeur.trim()));
        } catch (IllegalArgumentException inconnu) {
            return Optional.empty();
        }
    }
}
