package com.g4.msaigrc.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Maps the validated IAM roles array to ROLE_* authorities; actor identity remains the JWT uid claim. */
public class PlatformJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    private final JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        String uid = jwt.getClaimAsString("uid");
        if (uid == null || uid.isBlank()) {
            throw new OAuth2AuthenticationException(new OAuth2Error("invalid_token", "Required uid claim is missing.", null));
        }

        List<GrantedAuthority> authorities = new ArrayList<>(scopes.convert(jwt));
        Object claim = jwt.getClaims().get(PlatformRoles.ROLES_CLAIM);
        if (claim instanceof Collection<?> rawRoles) {
            List<String> roleNames = rawRoles.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .toList();
            PlatformRoles.parseAll(roleNames)
                    .forEach(role -> authorities.add(new SimpleGrantedAuthority(PlatformRoles.AUTHORITY_PREFIX + role.name())));
        }
        return new JwtAuthenticationToken(jwt, authorities, uid);
    }
}
