package com.g4.mscertificationdmia.security;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** The single place where token role strings become internal authorities (ROLE_xxx). */
@Component
public class RoleMapper {

    private final Map<String, String> externalToInternal = new HashMap<>();

    public RoleMapper(RolesProperties props) {
        externalToInternal.put(norm(props.researcher()), Roles.CHERCHEUR);
        externalToInternal.put(norm(props.agent()), Roles.AGENT_AGENCE);
        externalToInternal.put(norm(props.committee()), Roles.MEMBRE_COMITE);
        externalToInternal.put(norm(props.analyst()), Roles.ANALYSTE_CERT);
    }

    /** Unknown roles (MEDECIN, PHARMACIEN, ...) are ignored. */
    public Set<GrantedAuthority> toAuthorities(List<String> tokenRoles) {
        if (tokenRoles == null) return Set.of();
        return tokenRoles.stream()
                .map(r -> externalToInternal.get(norm(r)))
                .filter(r -> r != null)
                .<GrantedAuthority>map(r -> new SimpleGrantedAuthority("ROLE_" + r))
                .collect(Collectors.toSet());
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }
}
