package ma.smarthealth.g5.discharge.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;

@Configuration
public class G1JwtConfiguration {
    @Bean
    JwtDecoder jwtDecoder(Environment env,
            @Value("${discharge.auth.mode:g1}") String mode,
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwks,
            @Value("${spring.security.oauth2.resourceserver.jwt.audiences}") String audience) {
        if (!("g1".equals(mode) || "mock".equals(mode))) throw new IllegalStateException("Unsupported authentication mode");
        if ("mock".equals(mode) && !env.acceptsProfiles(Profiles.of("local & !mysql & !prod & !production")))
            throw new IllegalStateException("Mock authentication requires the isolated local profile");
        var decoder = NimbusJwtDecoder.withJwkSetUri(jwks).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer),
                jwt -> jwt.getExpiresAt() != null && jwt.getAudience().contains(audience)
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid expiry or audience", null))));
        return decoder;
    }
}
