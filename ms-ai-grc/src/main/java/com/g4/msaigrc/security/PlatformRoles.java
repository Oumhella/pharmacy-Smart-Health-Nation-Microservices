package com.g4.msaigrc.security;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public final class PlatformRoles {
    public static final String ROLES_CLAIM = "roles";
    public static final String AUTHORITY_PREFIX = "ROLE_";

    private PlatformRoles() { }

    public enum Role { CHERCHEUR, AGENT_AGENCE }

    public static Optional<Role> parse(String raw) {
        if (raw == null || raw.isBlank()) return Optional.empty();
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (normalized.startsWith(AUTHORITY_PREFIX)) normalized = normalized.substring(AUTHORITY_PREFIX.length());
        try {
            return Optional.of(Role.valueOf(normalized));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }

    public static List<Role> parseAll(Collection<String> rawNames) {
        Set<Role> roles = new LinkedHashSet<>();
        if (rawNames != null) rawNames.forEach(name -> parse(name).ifPresent(roles::add));
        return List.copyOf(roles);
    }
}
