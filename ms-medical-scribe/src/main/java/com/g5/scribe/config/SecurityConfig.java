package com.g5.scribe.config;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.core.env.Environment;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

@Configuration
public class SecurityConfig {
 public SecurityConfig(Environment environment) {
  String mode=environment.getProperty("scribe.auth.mode","g1");
  if(!"g1".equals(mode)&&!"mock".equals(mode))throw new IllegalStateException("Unsupported Scribe authentication mode");
  if("mock".equals(mode)&&!environment.acceptsProfiles(org.springframework.core.env.Profiles.of(
    "local & !mysql & !prod & !production","test & !mysql & !prod & !production")))
   throw new IllegalStateException("Mock authentication requires an isolated local or test profile");
 }
 @Bean
 @ConditionalOnProperty(name="scribe.auth.mode",havingValue="mock")
 SecurityFilterChain security(HttpSecurity http,Environment env) throws Exception {
  boolean local=env.acceptsProfiles(org.springframework.core.env.Profiles.of("local"));
  http.csrf(c->c.disable()).sessionManagement(s->s.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS));
  http.authorizeHttpRequests(a->a.anyRequest().hasRole("MEDECIN"));
  http.exceptionHandling(e->e.authenticationEntryPoint((r,s,x)->{s.setStatus(401);s.setContentType("application/problem+json");s.getWriter().write("{\"status\":401,\"detail\":\"Authentification medicale requise\"}");})
   .accessDeniedHandler((r,s,x)->{s.setStatus(403);s.setContentType("application/problem+json");s.getWriter().write("{\"status\":403,\"detail\":\"Acces reserve au medecin\"}");}));
  if(local) http.addFilterBefore(new OncePerRequestFilter() {
   protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException {
    // No user-supplied identity headers. Loopback binding is enforced by application-local.yml.
        String origin=req.getHeader("Origin");
    if(origin!=null&&!origin.equals("http://127.0.0.1:5173")&&!origin.equals("http://localhost:5173")&&!origin.equals("http://127.0.0.1:8015")) {res.setStatus(403);return;}
    var context=SecurityContextHolder.createEmptyContext();
    context.setAuthentication(new UsernamePasswordAuthenticationToken("INPE-DEMO-G5",null,List.of(new SimpleGrantedAuthority("ROLE_MEDECIN"))));
    SecurityContextHolder.setContext(context);
    try {chain.doFilter(req,res);} finally {SecurityContextHolder.clearContext();}
   }
  },BasicAuthenticationFilter.class);
  return http.build();
 }

    // G1 resource server: every request is validated here, independently of HDE.
    @Bean
    @ConditionalOnProperty(name="scribe.auth.mode",havingValue="g1",matchIfMissing=true)
    JwtDecoder g1Decoder(@Value("${scribe.auth.issuer}") String issuer,
            @Value("${scribe.auth.jwks-uri}") String jwks,
            @Value("${scribe.auth.audience}") String audience) {
        var decoder = NimbusJwtDecoder.withJwkSetUri(jwks).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(issuer),
                jwt -> jwt.getExpiresAt() != null && jwt.getAudience().contains(audience)
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Invalid expiry or audience", null))));
        return decoder;
    }

    @Bean
    @ConditionalOnProperty(name="scribe.auth.mode",havingValue="g1",matchIfMissing=true)
    SecurityFilterChain g1Security(HttpSecurity http) throws Exception {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            Object roles = jwt.getClaim("roles");
            return roles instanceof List<?> list && list.contains("MEDECIN")
                    ? List.of(new SimpleGrantedAuthority("ROLE_MEDECIN")) : List.of();
        });
        return http.csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.requestMatchers("/api/v1/scribe/**").hasRole("MEDECIN").anyRequest().denyAll())
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(converter))).build();
    }
}
