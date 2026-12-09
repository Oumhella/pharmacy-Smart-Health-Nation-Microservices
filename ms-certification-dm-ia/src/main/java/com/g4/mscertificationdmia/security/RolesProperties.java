package com.g4.mscertificationdmia.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** The role strings expected in the JWT `roles` claim (confirmed by Groupe D ms-identite-ins). */
@ConfigurationProperties(prefix = "s2.roles")
public record RolesProperties(
        @DefaultValue("CHERCHEUR") String researcher,
        @DefaultValue("AGENT_AGENCE") String agent,
        @DefaultValue("MEMBRE_COMITE_CERT") String committee,
        @DefaultValue("ANALYSTE_CERT") String analyst) {
}
