package ma.healthnation.pharmacy.config;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({DispensationSettings.class, TerritorySettings.class, PharmacyIntegrationSettings.class})
class DispensationConfiguration {

    @Bean
    SecurityFilterChain pharmacySecurity(HttpSecurity http) throws Exception {
        var jwtBearerTokenResolver = new DefaultBearerTokenResolver();
        return http.csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        // This one endpoint authenticates its own server-to-server bearer token.
                        .requestMatchers(HttpMethod.POST, "/api/v1/sentinel/pharmacy-integration-requests").permitAll()
                        // The integration endpoint validates its opaque server-to-server token itself.
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/sentinel/pharmacy-integration/shortage-alert-candidates").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/sentinel/public/pharmacies",
                                "/api/v1/sentinel/public/medications", "/api/v1/sentinel/public/availability").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server
                        // The integration endpoint validates its own shared bearer token in the controller.
                        // Keep that opaque token away from the JWT decoder; all other API paths remain JWT-only.
                        .bearerTokenResolver(request -> isIntegrationRequest(request)
                                ? null : jwtBearerTokenResolver.resolve(request))
                        .jwt(jwt -> {}))
                .build();
    }

    private static boolean isIntegrationRequest(HttpServletRequest request) {
        return (HttpMethod.POST.matches(request.getMethod())
                    && "/api/v1/sentinel/pharmacy-integration-requests".equals(request.getServletPath()))
                || (HttpMethod.GET.matches(request.getMethod())
                    && "/api/v1/sentinel/pharmacy-integration/shortage-alert-candidates"
                            .equals(request.getServletPath()));
    }

    @Bean
    RestClient dispensationRestClient(RestClient.Builder builder) {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        var factory = new JdkClientHttpRequestFactory(client);
        factory.setReadTimeout(Duration.ofSeconds(4));
        return builder.requestFactory(factory).build();
    }
}
