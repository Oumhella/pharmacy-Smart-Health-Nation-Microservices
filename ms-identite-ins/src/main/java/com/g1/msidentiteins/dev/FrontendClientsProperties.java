package com.g1.msidentiteins.dev;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Login clients of the groups' frontends ({@code identity.frontend-clients.<name>.*}), seeded by
 * {@link DevRegisteredClientSeeder}: {@code authorization_code} with PKCE (S256), users log in on the
 * G1 login page and are sent back to one of the registered {@code redirect-uris}.
 * <ul>
 *     <li>no {@code client-secret}: <b>public</b> client, for an app that exchanges the code in the
 *     browser (React, Vue...). No secret, PKCE mandatory; it renews its access token with a refresh
 *     token sent with its {@code client_id} only;</li>
 *     <li>with a {@code client-secret}: confidential client (the frontend's own server exchanges the
 *     code and refreshes with the secret).</li>
 * </ul>
 * Refresh tokens are rotated (each works once, the response carries the next one) and expire after
 * {@code refresh-token-ttl} (default 8 h, renewed with each rotation): a user active at least once in
 * that window stays logged in; a deactivated account cannot refresh.
 * <p>
 * A client without a client id or without a redirect URI is not created, so a deployment only gets
 * the clients it configures. Adding a frontend = adding an entry in application.yml.
 */
@ConfigurationProperties("identity")
public record FrontendClientsProperties(Map<String, FrontendClient> frontendClients) {

    static final Duration DEFAULT_REFRESH_TTL = Duration.ofHours(8);

    public FrontendClientsProperties {
        frontendClients = frontendClients == null ? Map.of() : Map.copyOf(frontendClients);
    }

    /**
     * One frontend login client.
     *
     * @param clientId       the {@code client_id} the frontend sends
     * @param clientSecret   empty = public client (PKCE only); otherwise its secret ({@code {bcrypt}}-encoded)
     * @param redirectUris   exact return URLs (character for character the {@code redirect_uri} sent)
     * @param accessTokenTtl  access-token lifetime (default 15 min)
     * @param refreshTokenTtl refresh-token lifetime (default 8 h)
     * @param postLogoutRedirectUris exact URLs the browser may be sent back to after the OIDC logout
     *                               ({@code /connect/logout?post_logout_redirect_uri=...}); empty = none
     */
    public record FrontendClient(String clientId, String clientSecret, List<String> redirectUris, Duration accessTokenTtl,
                                 Duration refreshTokenTtl, List<String> postLogoutRedirectUris) {

        public FrontendClient {
            redirectUris = clean(redirectUris);
            postLogoutRedirectUris = clean(postLogoutRedirectUris);
            accessTokenTtl = accessTokenTtl == null ? ServiceClientsProperties.DEFAULT_TTL : accessTokenTtl;
            refreshTokenTtl = refreshTokenTtl == null ? DEFAULT_REFRESH_TTL : refreshTokenTtl;
        }

        private static List<String> clean(List<String> uris) {
            return uris == null ? List.of()
                    : uris.stream().filter(uri -> uri != null && !uri.isBlank()).map(String::trim).toList();
        }

        boolean configured() {
            return clientId != null && !clientId.isBlank() && !redirectUris.isEmpty();
        }

        boolean isPublic() {
            return clientSecret == null || clientSecret.isBlank();
        }
    }
}
