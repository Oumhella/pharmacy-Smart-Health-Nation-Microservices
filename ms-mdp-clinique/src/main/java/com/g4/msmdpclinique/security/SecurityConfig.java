package com.g4.msmdpclinique.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.service.AuditEventService;
import com.g4.msmdpclinique.service.PatientReadService;
import com.g4.msmdpclinique.web.ApiErrors;
import com.g4.msmdpclinique.web.ErrorCodes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.access.BearerTokenAccessDeniedHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

import java.io.IOException;

/** Two stateless chains: public operational endpoints, then the FHIR API as a resource server. */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    /** Service scope of G3's Hub client (machine caller), not a user role. */
    private static final String STATS_READ_AUTHORITY = "SCOPE_stats.read";

    @Bean
    @Order(1)
    SecurityFilterChain publicSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/health", "/metrics", "/info", "/docs", "/docs/**",
                        "/swagger-ui/**", "/v3/api-docs/**")
                .authorizeHttpRequests(authorize -> authorize.anyRequest().permitAll())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable);
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain fhirSecurityFilterChain(HttpSecurity http, ObjectMapper objectMapper,
                                                AuditEventService audit, PatientReadService patients,
                                                ConsultationRepository consultations) throws Exception {
        AuthenticationEntryPoint entryPoint = jsonEntryPoint(objectMapper);
        AccessDeniedHandler deniedHandler = jsonAccessDeniedHandler(objectMapper);
        http
                .securityMatcher("/fhir/**")
                .authorizeHttpRequests(authorize -> authorize
                        // Every method, so that HEAD (served by the GET handler) is gated too.
                        .requestMatchers("/fhir/v1/mdp/stats").hasAuthority(STATS_READ_AUTHORITY)
                        .anyRequest().authenticated())
                // Writes, then reads: each filter only looks at its own methods.
                .addFilterAfter(new PermissionMatrixFilter(audit, objectMapper), AuthorizationFilter.class)
                .addFilterAfter(new ReadPermissionFilter(patients, consultations, audit, objectMapper),
                        AuthorizationFilter.class)
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(new PlatformJwtAuthenticationConverter()))
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable);
        return http.build();
    }

    private static AuthenticationEntryPoint jsonEntryPoint(ObjectMapper objectMapper) {
        BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
        return (request, response, exception) -> {
            bearer.commence(request, response, exception);
            write(request, response, objectMapper, HttpStatus.UNAUTHORIZED, ErrorCodes.UNAUTHENTICATED,
                    "Authentification requise (jeton Bearer valide).");
        };
    }

    private static AccessDeniedHandler jsonAccessDeniedHandler(ObjectMapper objectMapper) {
        BearerTokenAccessDeniedHandler bearer = new BearerTokenAccessDeniedHandler();
        return (request, response, exception) -> {
            bearer.handle(request, response, exception);
            write(request, response, objectMapper, HttpStatus.FORBIDDEN, ErrorCodes.FORBIDDEN, "Accès refusé.");
        };
    }

    private static void write(HttpServletRequest request, HttpServletResponse response, ObjectMapper objectMapper,
                              HttpStatus status, ErrorCodes code, String message) throws IOException {
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), ApiErrors.of(status, code, message, request));
    }
}
