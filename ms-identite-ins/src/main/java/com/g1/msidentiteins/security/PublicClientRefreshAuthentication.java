package com.g1.msidentiteins.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.web.authentication.AuthenticationConverter;

import java.util.Map;

/**
 * Client authentication of a <b>public</b> client (no secret, {@code client_id} only) on the two
 * requests it makes after the login: {@code grant_type=refresh_token} on {@code /oauth2/token} and
 * token revocation on {@code /oauth2/revoke} (logout). Spring Authorization Server only accepts a
 * public client on the code exchange with PKCE; this converter + provider pair, registered before
 * the built-in ones, covers these two requests and nothing else.
 * <p>
 * The client must be registered with {@link ClientAuthenticationMethod#NONE} and the
 * {@code refresh_token} grant. The refresh token itself stays bound to the client that obtained it
 * (checked by Spring Authorization Server), so a {@code client_id} alone cannot use another client's token.
 */
public final class PublicClientRefreshAuthentication {

    /** Marks the authentication requests built by {@link Converter}, so the provider ignores the PKCE ones. */
    static final String MARKER = "g1_public_client_refresh";

    private PublicClientRefreshAuthentication() {
    }

    /** Recognises a refresh / revocation request carrying only a {@code client_id} (no secret, no assertion). */
    public static final class Converter implements AuthenticationConverter {

        @Override
        public Authentication convert(HttpServletRequest request) {
            if (!"POST".equals(request.getMethod()) || request.getHeader(HttpHeaders.AUTHORIZATION) != null) {
                return null;
            }
            boolean refresh = AuthorizationGrantType.REFRESH_TOKEN.getValue()
                    .equals(request.getParameter(OAuth2ParameterNames.GRANT_TYPE));
            boolean revoke = request.getRequestURI().endsWith("/oauth2/revoke");
            if (!refresh && !revoke) {
                return null;
            }
            if (request.getParameter(OAuth2ParameterNames.CLIENT_SECRET) != null
                    || request.getParameter(OAuth2ParameterNames.CLIENT_ASSERTION) != null) {
                return null;
            }
            String[] clientIds = request.getParameterValues(OAuth2ParameterNames.CLIENT_ID);
            if (clientIds == null || clientIds.length != 1 || clientIds[0].isBlank()) {
                return null;
            }
            return new OAuth2ClientAuthenticationToken(clientIds[0], ClientAuthenticationMethod.NONE, null,
                    Map.of(MARKER, true));
        }
    }

    /** Authenticates the client if it is a registered public client allowed to refresh. */
    public static final class Provider implements AuthenticationProvider {

        private final RegisteredClientRepository clients;

        public Provider(RegisteredClientRepository clients) {
            this.clients = clients;
        }

        @Override
        public Authentication authenticate(Authentication authentication) {
            OAuth2ClientAuthenticationToken request = (OAuth2ClientAuthenticationToken) authentication;
            if (!ClientAuthenticationMethod.NONE.equals(request.getClientAuthenticationMethod())
                    || !Boolean.TRUE.equals(request.getAdditionalParameters().get(MARKER))) {
                return null;
            }
            RegisteredClient client = clients.findByClientId((String) request.getPrincipal());
            if (client == null
                    || !client.getClientAuthenticationMethods().contains(ClientAuthenticationMethod.NONE)
                    || !client.getAuthorizationGrantTypes().contains(AuthorizationGrantType.REFRESH_TOKEN)) {
                throw new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.INVALID_CLIENT));
            }
            return new OAuth2ClientAuthenticationToken(client, ClientAuthenticationMethod.NONE, null);
        }

        @Override
        public boolean supports(Class<?> authentication) {
            return OAuth2ClientAuthenticationToken.class.isAssignableFrom(authentication);
        }
    }
}
