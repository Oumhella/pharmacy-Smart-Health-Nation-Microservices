package com.g1.msidentiteins.dev;

import com.g1.msidentiteins.security.MethodSecurityConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.oidc.OidcScopes;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/**
 * Inserts the platform's OAuth2 clients if they do not exist yet. Active when
 * {@code identity.seed-clients=true}: always in the {@code dev} profile (with local defaults), and on
 * a deployed instance when {@code SEED_CLIENTS=true}, where every secret and the redirect URI must
 * come from environment variables (no defaults: startup fails if one is missing). An existing client
 * is updated to match the configuration at startup (e.g. a new secret or redirect URI in .env); its
 * id and secret hash are kept when nothing changed.
 * <ul>
 *     <li>the platform dev client: frontend login (authorization_code + PKCE, refresh_token) and
 *     client_credentials;</li>
 *     <li>the back-office client: client_credentials with the {@code comptes.gestion} scope, to call
 *     the account-management API;</li>
 *     <li>the other groups' machine clients ({@link ServiceClientsProperties}): client_credentials with
 *     their scopes, each created only if its secret is set;</li>
 *     <li>the groups' frontend login clients ({@link FrontendClientsProperties}): authorization_code
 *     with PKCE and rotated refresh tokens, public (no secret) or confidential, each created only if
 *     it has a redirect URI.</li>
 * </ul>
 */
@Component
@ConditionalOnProperty(name = "identity.seed-clients", havingValue = "true")
@EnableConfigurationProperties({DevClientProperties.class, DevBackofficeClientProperties.class, ServiceClientsProperties.class,
        FrontendClientsProperties.class})
class DevRegisteredClientSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevRegisteredClientSeeder.class);

    private final RegisteredClientRepository clients;
    private final PasswordEncoder passwordEncoder;
    private final DevClientProperties properties;
    private final DevBackofficeClientProperties backoffice;
    private final ServiceClientsProperties serviceClients;
    private final FrontendClientsProperties frontendClients;

    DevRegisteredClientSeeder(RegisteredClientRepository clients, PasswordEncoder passwordEncoder,
                              DevClientProperties properties, DevBackofficeClientProperties backoffice,
                              ServiceClientsProperties serviceClients, FrontendClientsProperties frontendClients) {
        this.clients = clients;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.backoffice = backoffice;
        this.serviceClients = serviceClients;
        this.frontendClients = frontendClients;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed(properties.clientSecret(), RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(properties.clientId())
                .clientIdIssuedAt(Instant.now())
                .clientSecret(passwordEncoder.encode(properties.clientSecret()))
                .clientName("Platform dev client")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                .redirectUri(properties.redirectUri())
                .scope(OidcScopes.OPENID)
                .scope(OidcScopes.PROFILE)
                .clientSettings(ClientSettings.builder()
                        .requireProofKey(true)                  // PKCE for authorization_code
                        .build())
                .tokenSettings(TokenSettings.builder()
                        .accessTokenTimeToLive(properties.accessTokenTtl())
                        .reuseRefreshTokens(false)              // rotate refresh tokens
                        .build())
                .build());

        seed(backoffice.clientSecret(), RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(backoffice.clientId())
                .clientIdIssuedAt(Instant.now())
                .clientSecret(passwordEncoder.encode(backoffice.clientSecret()))
                .clientName("Platform back-office (dev)")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .scope(MethodSecurityConfig.ACCOUNT_MANAGEMENT_SCOPE)
                .tokenSettings(TokenSettings.builder()
                        .accessTokenTimeToLive(backoffice.accessTokenTtl())
                        .build())
                .build());

        serviceClients.serviceClients().forEach((name, client) -> {
            if (!client.configured()) {
                log.info("OAuth2 service client '{}' not configured (no secret): not created", name);
                return;
            }
            seed(client.clientSecret(), RegisteredClient.withId(UUID.randomUUID().toString())
                    .clientId(client.clientId())
                    .clientIdIssuedAt(Instant.now())
                    .clientSecret(passwordEncoder.encode(client.clientSecret()))
                    .clientName("Service client " + name)
                    .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                    .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                    .scopes(scopes -> scopes.addAll(client.scopes()))
                    .tokenSettings(TokenSettings.builder()
                            .accessTokenTimeToLive(client.accessTokenTtl())
                            .build())
                    .build());
        });

        frontendClients.frontendClients().forEach((name, client) -> {
            if (!client.configured()) {
                log.info("OAuth2 frontend client '{}' not configured (no redirect URI): not created", name);
                return;
            }
            RegisteredClient.Builder builder = RegisteredClient.withId(UUID.randomUUID().toString())
                    .clientId(client.clientId())
                    .clientIdIssuedAt(Instant.now())
                    .clientName("Frontend " + name)
                    .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                    .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
                    .redirectUris(uris -> uris.addAll(client.redirectUris()))
                    // OIDC logout (/connect/logout): where the browser may return after the session ends
                    .postLogoutRedirectUris(uris -> uris.addAll(client.postLogoutRedirectUris()))
                    .scope(OidcScopes.OPENID)
                    .scope(OidcScopes.PROFILE)
                    .clientSettings(ClientSettings.builder()
                            .requireProofKey(true)              // PKCE (S256) mandatory
                            .requireAuthorizationConsent(false)
                            .build())
                    .tokenSettings(TokenSettings.builder()
                            .accessTokenTimeToLive(client.accessTokenTtl())
                            .refreshTokenTimeToLive(client.refreshTokenTtl())
                            .reuseRefreshTokens(false)          // rotated: each refresh token works once
                            .build());
            if (client.isPublic()) {
                // browser app: no secret to keep, PKCE proves the code exchange; refresh with client_id
                // only (PublicClientRefreshAuthentication), refresh tokens rotated
                builder.clientAuthenticationMethod(ClientAuthenticationMethod.NONE);
            } else {
                builder.clientSecret(passwordEncoder.encode(client.clientSecret()))
                        .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
            }
            seed(client.isPublic() ? null : client.clientSecret(), builder.build());
        });
    }

    /**
     * Creates the client, or brings an existing one in line with the configuration (grant types,
     * scopes, redirect URIs, token settings, secret). The existing secret hash is kept when the
     * configured secret still matches it, so an unchanged configuration changes nothing.
     */
    private void seed(String rawSecret, RegisteredClient client) {
        RegisteredClient existing = clients.findByClientId(client.getClientId());
        if (existing != null) {
            RegisteredClient.Builder synced = RegisteredClient.from(client)
                    .id(existing.getId())
                    .clientIdIssuedAt(existing.getClientIdIssuedAt());
            if (rawSecret != null && existing.getClientSecret() != null
                    && passwordEncoder.matches(rawSecret, existing.getClientSecret())) {
                synced.clientSecret(existing.getClientSecret());
            }
            RegisteredClient updated = synced.build();
            if (updated.equals(existing)) {
                log.info("OAuth2 client '{}' already registered", client.getClientId());
            } else {
                clients.save(updated);
                log.info("OAuth2 client '{}' updated from the configuration", client.getClientId());
            }
            return;
        }
        try {
            clients.save(client);
            log.info("Seeded OAuth2 client '{}' (identity.seed-clients=true)", client.getClientId());
        } catch (DuplicateKeyException e) {
            // Another instance seeded it concurrently (unique index on client_id).
            log.info("OAuth2 client '{}' already registered", client.getClientId());
        }
    }
}
