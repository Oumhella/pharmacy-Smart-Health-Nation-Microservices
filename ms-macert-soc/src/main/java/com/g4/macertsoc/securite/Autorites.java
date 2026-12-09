package com.g4.macertsoc.securite;

/**
 * Autorités Spring Security de S3. Les trois premières viennent de la claim {@code roles} ;
 * {@code REFERENT} est déduite de l'annuaire des référents (D8) ; {@code SERVICE} marque un jeton
 * {@code client_credentials} (appel d'un autre service, {@code sub} = nom du service).
 */
public final class Autorites {

    public static final String ANALYSTE_CERT = "ANALYSTE_CERT";
    public static final String DECLARANT_HOPITAL = "DECLARANT_HOPITAL";
    public static final String SUPER_ADMIN = "SUPER_ADMIN";
    public static final String REFERENT = "REFERENT";
    public static final String SERVICE = "SERVICE";

    /** Scope de service du Health Data Hub pour {@code GET /stats} (§9.9, D22), lu dans la claim {@code scope}. */
    public static final String SCOPE_STATS = "SCOPE_stats.read";

    /** Préfixe attendu par {@code hasRole(...)}. */
    public static final String PREFIXE = "ROLE_";

    private Autorites() {
    }
}
