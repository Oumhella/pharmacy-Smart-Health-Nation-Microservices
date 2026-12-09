package com.g4.mscertificationdmia.security;

/** Internal role names, fixed in code. Groupe D's strings are mapped onto these by RoleMapper. */
public final class Roles {
    public static final String CHERCHEUR = "CHERCHEUR";
    public static final String AGENT_AGENCE = "AGENT_AGENCE";
    public static final String MEMBRE_COMITE = "MEMBRE_COMITE";
    public static final String ANALYSTE_CERT = "ANALYSTE_CERT";
    /** Any client_credentials token (no uid, no roles). Which service it is comes from {@code sub}. */
    public static final String SERVICE = "SERVICE";

    /** Scope carried by the Health Data Hub's service token for GET /stats. */
    public static final String SCOPE_STATS_READ = "SCOPE_stats.read";

    private Roles() {}
}
