package com.g4.mscertificationdmia.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Turns a validated G1 token into an authentication.
 * <ul>
 *   <li>User token ({@code uid} claim): {@code ROLE_*} mapped by {@link RoleMapper}; the principal name is the uid.</li>
 *   <li>Service token ({@code client_credentials}: no {@code uid}, no {@code roles}): {@code ROLE_SERVICE};
 *       the principal name is {@code sub}, which G1 sets to the exact service name (S3 contract D9).</li>
 * </ul>
 * Scopes ({@code scope} claim, list or space-separated string) become {@code SCOPE_*}, e.g. {@code SCOPE_stats.read}.
 */
public class S2JwtConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    static final String CLAIM_UID = "uid";
    static final String CLAIM_ROLES = "roles";

    private final RoleMapper roleMapper;

    public S2JwtConverter(RoleMapper roleMapper) {
        this.roleMapper = roleMapper;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        List<GrantedAuthority> authorities = new ArrayList<>();
        String name;
        if (isServiceToken(jwt)) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + Roles.SERVICE));
            name = jwt.getSubject();
        } else {
            authorities.addAll(roleMapper.toAuthorities(jwt.getClaimAsStringList(CLAIM_ROLES)));
            name = jwt.getClaimAsString(CLAIM_UID);
        }
        scopes(jwt).forEach(s -> authorities.add(new SimpleGrantedAuthority("SCOPE_" + s)));
        return new JwtAuthenticationToken(jwt, authorities, name);
    }

    /** A token without uid and without roles, but with a subject, is a service (client_credentials) token. */
    public static boolean isServiceToken(Jwt jwt) {
        boolean noUid = !StringUtils.hasText(jwt.getClaimAsString(CLAIM_UID));
        Object roles = jwt.getClaims().get(CLAIM_ROLES);
        boolean noRoles = roles == null
                || (roles instanceof Collection<?> c && c.isEmpty())
                || (roles instanceof String s && s.isBlank());
        return noUid && noRoles && StringUtils.hasText(jwt.getSubject());
    }

    static List<String> scopes(Jwt jwt) {
        Object raw = jwt.getClaims().get("scope");
        if (raw == null) raw = jwt.getClaims().get("scp");
        if (raw instanceof String text) {
            return List.of(text.trim().split("\\s+")).stream().filter(StringUtils::hasText).toList();
        }
        if (raw instanceof Collection<?> values) {
            return values.stream().filter(v -> v != null).map(String::valueOf).filter(StringUtils::hasText).toList();
        }
        return List.of();
    }
}
