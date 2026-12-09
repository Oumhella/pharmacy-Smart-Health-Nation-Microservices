package com.g4.macertsoc.securite;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Routes d'essai {@code /api/v1/macert/essai/**} pour tester le socle transverse (erreurs, idempotence,
 * corrélation) avec des contrôleurs de test, sans entrer en conflit avec les vraies routes métier.
 * Jeton G1 obligatoire (même conversion que l'API), sans règle de rôle.
 */
@TestConfiguration
public class RoutesEssai {

    public static final String ESSAI = "/api/v1/macert/essai";

    @Bean
    @Order(0)
    SecurityFilterChain chaineEssai(HttpSecurity http, ConvertisseurJeton convertisseur) throws Exception {
        http.securityMatcher(ESSAI + "/**")
                .authorizeHttpRequests(a -> a.anyRequest().authenticated())
                .oauth2ResourceServer(o -> o.jwt(jwt -> jwt.jwtAuthenticationConverter(convertisseur)))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable);
        return http.build();
    }
}
