package com.g4.msmdpclinique.dev;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

/** Mints tokens shaped like those of ms-identite-ins; same guards as {@link DevTokenConfig}. */
@RestController
@Profile("dev")
@ConditionalOnProperty(name = "mdp.dev.token-mint.enabled", havingValue = "true")
public class DevTokenController {

    private static final Duration LIFETIME = Duration.ofMinutes(15);

    private final RSAKey key;
    private final String issuer;
    private final String audience;

    DevTokenController(RSAKey devSigningKey,
                       @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
                       @Value("${spring.security.oauth2.resourceserver.jwt.audiences}") String audience) {
        this.key = devSigningKey;
        this.issuer = issuer;
        this.audience = audience;
    }

    /** {@code sub} is for a service token: send it alone, without {@code uid} or {@code roles}. */
    public record TokenRequest(String uid, List<String> roles, String inpe, List<String> scopes, String ins,
                               @JsonProperty("etablissement_actif") String etablissementActif, String sub) {
    }

    @PostMapping("/dev/mint-token")
    public Map<String, Object> mint(@RequestBody TokenRequest request) throws JOSEException {
        Instant now = Instant.now();
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .audience(audience)
                .subject(request.sub() != null ? request.sub() : "dev-user-" + request.uid() + "@localhost")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(LIFETIME)))
                .claim("uid", request.uid())
                .claim("roles", request.roles())
                .claim("inpe", request.inpe())
                .claim("ins", request.ins())
                .claim("etablissement_actif", request.etablissementActif())
                // A list, as ms-identite-ins (Spring Authorization Server) emits it.
                .claim("scope", request.scopes());
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(),
                claims.build());
        jwt.sign(new RSASSASigner(key));
        return Map.of("access_token", jwt.serialize(), "token_type", "Bearer", "expires_in", LIFETIME.toSeconds());
    }
}
