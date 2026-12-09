package com.g3.msrecherche.security;

/**
 * Rôles IAM de la plateforme (contrat du groupe INS, claim "roles" du JWT).
 * Ce service garde sa propre copie ; seuls CHERCHEUR et COMITE_RECHERCHE le concernent directement.
 */
public enum PlatformRole {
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
    SUPER_ADMIN
}
