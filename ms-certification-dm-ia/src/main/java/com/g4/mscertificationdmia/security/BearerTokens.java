package com.g4.mscertificationdmia.security;

import com.g4.mscertificationdmia.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * The caller's raw JWT, for forwarding to S1 (spec 8.3). Works only on the request thread:
 * background jobs have no token and must not make outgoing calls.
 */
public final class BearerTokens {

    private BearerTokens() {}

    public static String current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwt) {
            return jwt.getToken().getTokenValue();
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "No caller token available.");
    }
}
