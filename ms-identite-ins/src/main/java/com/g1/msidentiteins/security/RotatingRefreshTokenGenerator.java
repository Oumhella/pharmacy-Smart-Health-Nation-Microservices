package com.g1.msidentiteins.security;

import org.springframework.security.crypto.keygen.Base64StringKeyGenerator;
import org.springframework.security.crypto.keygen.StringKeyGenerator;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;

import java.time.Instant;
import java.util.Base64;

/**
 * Opaque refresh tokens for every client that has the {@code refresh_token} grant, <b>public clients
 * included</b>. Spring Authorization Server's own {@code OAuth2RefreshTokenGenerator} never issues
 * one to a public client; the groups' browser frontends (e.g. Pharmacy Sentinel) need one to renew
 * their 15-minute access token without sending the user through the login again.
 * <p>
 * Safeguards, set per client in {@code DevRegisteredClientSeeder}: rotation on every use (the old
 * refresh token stops working), a limited lifetime, and the account checks of
 * {@link AccessTokenCustomizer} (a deactivated account cannot refresh). Same format as the default
 * generator (96 random bytes, base64url).
 */
public final class RotatingRefreshTokenGenerator implements OAuth2TokenGenerator<OAuth2RefreshToken> {

    private final StringKeyGenerator keys = new Base64StringKeyGenerator(Base64.getUrlEncoder().withoutPadding(), 96);

    @Override
    public OAuth2RefreshToken generate(OAuth2TokenContext context) {
        if (!OAuth2TokenType.REFRESH_TOKEN.equals(context.getTokenType())) {
            return null;
        }
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(context.getRegisteredClient().getTokenSettings().getRefreshTokenTimeToLive());
        return new OAuth2RefreshToken(keys.generateKey(), issuedAt, expiresAt);
    }
}
