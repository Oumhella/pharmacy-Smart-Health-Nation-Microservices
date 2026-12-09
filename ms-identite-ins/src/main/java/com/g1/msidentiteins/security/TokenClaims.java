package com.g1.msidentiteins.security;

/**
 * Names of the custom claims in access tokens issued to users (and of the related authorization
 * request parameter). The platform-wide contract for every service reading these tokens.
 */
public final class TokenClaims {

    /** Account id ({@code users.id}) as a string: the "identifiant unique" other services link to. */
    public static final String UID = "uid";
    /** Account e-mail (login identifier). */
    public static final String EMAIL = "email";
    /** Seeded INPE (identifiant national du professionnel de santé): MEDECIN / PHARMACIEN accounts only. */
    public static final String INPE = "inpe";
    /** INS of the patient's MPI identity (current INS, merges followed): PATIENT accounts only. */
    public static final String INS = PlatformRoles.INS_CLAIM;
    /** Roles: see {@link PlatformRoles#ROLES_CLAIM}. */
    public static final String ROLES = PlatformRoles.ROLES_CLAIM;
    /** Établissements the user may act for (MEDECIN, DECLARANT_HOPITAL, RECEPTIONNISTE only). */
    public static final String ETABLISSEMENTS = "etablissements";
    /** The établissement selected for this session; permissions are checked against it. */
    public static final String ETABLISSEMENT_ACTIF = "etablissement_actif";

    /**
     * Optional parameter of the {@code /oauth2/authorize} request selecting {@link #ETABLISSEMENT_ACTIF}
     * (e.g. {@code &etablissement_id=CHU-RAB-01}). Must be one of the user's authorised établissements.
     */
    public static final String ETABLISSEMENT_PARAMETER = "etablissement_id";

    private TokenClaims() {
    }
}
