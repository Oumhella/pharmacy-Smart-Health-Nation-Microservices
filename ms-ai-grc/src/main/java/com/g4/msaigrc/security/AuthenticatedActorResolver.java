package com.g4.msaigrc.security;

import com.g4.msaigrc.domain.TransitionActor;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.List;

public final class AuthenticatedActorResolver {
    private AuthenticatedActorResolver() { }

    public static TransitionActor from(Jwt jwt) {
        Object rolesClaim = jwt.getClaims().get(PlatformRoles.ROLES_CLAIM);
        List<String> roles = rolesClaim instanceof Collection<?> values
                ? values.stream().filter(String.class::isInstance).map(String.class::cast)
                        .flatMap(value -> PlatformRoles.parse(value).stream()).map(Enum::name).distinct().toList()
                : List.of();
        return new TransitionActor(jwt.getClaimAsString("uid"), roles);
    }
}
