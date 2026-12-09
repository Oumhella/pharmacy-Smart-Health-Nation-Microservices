package com.g4.mscertificationdmia.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.MediaType;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * LOCAL DEVELOPMENT ONLY (profile "dev"). Stands in for Groupe D's ms-identite-ins:
 * serves a JWKS and mints RS256 tokens. The key is regenerated at every start.
 * Never enable the "dev" profile on Proxmox.
 */
@Profile("dev")
@RestController
@RequestMapping("/dev")
class DevAuthController {

    private final RSAKey rsaKey;
    private final String audience;

    DevAuthController(@Value("${s2.security.audience:}") String audience) throws JOSEException {
        this.rsaKey = new RSAKeyGenerator(2048).keyID("s2-dev-key").generate();
        this.audience = audience;
    }

    @GetMapping(value = "/jwks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    Map<String, Object> jwks() {
        return new JWKSet(rsaKey.toPublicJWK()).toJSONObject();   // public part only
    }

    /** User token. GET /dev/token?uid=u-1042&roles=CHERCHEUR,AGENT_AGENCE */
    @GetMapping("/token")
    Map<String, String> token(@RequestParam String uid,
                              @RequestParam(defaultValue = "") List<String> roles,
                              @RequestParam(defaultValue = "3600") long ttlSeconds) throws JOSEException {
        JWTClaimsSet.Builder claims = base(uid, ttlSeconds).claim("uid", uid).claim("roles", roles);
        return Map.of("token", sign(claims.build()));
    }

    /**
     * Service (client_credentials) token, like the ones G1 issues to other services.
     * GET /dev/service-token?sub=ms-macert-soc            (M2 caller)
     * GET /dev/service-token?sub=ms-entrepot-omop&scope=stats.read   (supervision Hub)
     */
    @GetMapping("/service-token")
    Map<String, String> serviceToken(@RequestParam String sub,
                                     @RequestParam(defaultValue = "") List<String> scope,
                                     @RequestParam(defaultValue = "3600") long ttlSeconds) throws JOSEException {
        JWTClaimsSet.Builder claims = base(sub, ttlSeconds);
        if (!scope.isEmpty()) claims.claim("scope", scope);
        return Map.of("token", sign(claims.build()));
    }

    private JWTClaimsSet.Builder base(String subject, long ttlSeconds) {
        Instant now = Instant.now();
        JWTClaimsSet.Builder b = new JWTClaimsSet.Builder()
                .subject(subject)
                .issuer("s2-dev")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(ttlSeconds)));
        if (StringUtils.hasText(audience)) b.audience(audience);
        return b;
    }

    private String sign(JWTClaimsSet claims) throws JOSEException {
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(rsaKey.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(rsaKey));
        return jwt.serialize();
    }
}
