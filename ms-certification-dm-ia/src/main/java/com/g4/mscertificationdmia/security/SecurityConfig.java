package com.g4.mscertificationdmia.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

@Configuration
@EnableMethodSecurity
@EnableConfigurationProperties(RolesProperties.class)
public class SecurityConfig {

    static final String API = "/api/v1/certification";

    @Bean
    SecurityFilterChain chain(HttpSecurity http, S2JwtConverter converter, JsonSecurityErrorHandler errors,
                              @Value("${s2.m2.allowed-callers:ms-macert-soc}") List<String> m2Callers)
            throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers(API + "/public/**",
                                "/actuator/health/**", "/actuator/prometheus",
                                "/docs", "/docs/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        // M2 (S3 contract v2.3 §10.2): only S3's client_credentials token
                        .requestMatchers(HttpMethod.POST, API + "/incidents").access(serviceNamed(m2Callers))
                        // Supervision (Health Data Hub): service scope, not a user role
                        .requestMatchers(HttpMethod.GET, API + "/stats").hasAuthority(Roles.SCOPE_STATS_READ)
                        // Every other route: authenticated + @PreAuthorize on the controller method
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint(errors).accessDeniedHandler(errors))
                .oauth2ResourceServer(o -> o
                        .jwt(j -> j.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors));
        return http.build();
    }

    @Bean
    S2JwtConverter jwtAuthenticationConverter(RoleMapper roleMapper) {
        return new S2JwtConverter(roleMapper);
    }

    /**
     * RS256 via JWKS (ms-identite-ins). Checks exp/nbf, then iss and aud when configured, then that the token
     * is either a user token (uid claim) or a service token (sub, no uid, no roles).
     */
    @Bean
    JwtDecoder jwtDecoder(@Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri}") String jwkSetUri,
                          @Value("${s2.security.issuer:}") String issuer,
                          @Value("${s2.security.audience:}") String audience) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();

        List<OAuth2TokenValidator<Jwt>> validators = new ArrayList<>();
        validators.add(StringUtils.hasText(issuer)
                ? JwtValidators.createDefaultWithIssuer(issuer)   // exp/nbf + iss
                : JwtValidators.createDefault());                 // exp/nbf only until Groupe D confirms iss
        if (StringUtils.hasText(audience)) {
            validators.add(new JwtClaimValidator<List<String>>("aud",
                    aud -> aud != null && aud.contains(audience)));
        }
        validators.add(SecurityConfig::userOrServiceToken);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validators));
        return decoder;
    }

    static OAuth2TokenValidatorResult userOrServiceToken(Jwt jwt) {
        if (StringUtils.hasText(jwt.getClaimAsString(S2JwtConverter.CLAIM_UID)) || S2JwtConverter.isServiceToken(jwt)) {
            return OAuth2TokenValidatorResult.success();
        }
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error("invalid_token", "Token has neither a uid claim nor a service subject", null));
    }

    /** A client_credentials token whose sub is one of the expected service names. */
    static AuthorizationManager<RequestAuthorizationContext> serviceNamed(Collection<String> serviceNames) {
        Set<String> allowed = Set.copyOf(serviceNames.stream().map(String::trim).filter(StringUtils::hasText).toList());
        return (authentication, context) -> {
            var auth = authentication.get();
            boolean ok = auth instanceof JwtAuthenticationToken jwt
                    && S2JwtConverter.isServiceToken(jwt.getToken())
                    && allowed.contains(jwt.getToken().getSubject());
            return new AuthorizationDecision(ok);
        };
    }
}
