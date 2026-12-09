package com.g4.macertsoc.securite;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.erreur.Erreurs;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

import java.util.List;

import static com.g4.macertsoc.securite.Autorites.ANALYSTE_CERT;
import static com.g4.macertsoc.securite.Autorites.DECLARANT_HOPITAL;
import static com.g4.macertsoc.securite.Autorites.REFERENT;
import static com.g4.macertsoc.securite.Autorites.SERVICE;
import static com.g4.macertsoc.securite.Autorites.SUPER_ADMIN;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

/**
 * Sécurité de S3 (§8.1, §9.1) : trois chaînes sans session.
 * <ol>
 *     <li>sondes et documentation publiques : santé, Prometheus, {@code /docs} ;</li>
 *     <li>l'API {@code /api/v1/macert/**} : jeton G1 obligatoire et rôles par route (tableau du §9.1) ;</li>
 *     <li>tout le reste est refusé (sauf {@code /error}).</li>
 * </ol>
 * Le périmètre fin (établissement du RSSI, service du référent) est vérifié ensuite par {@link Cloisonnement}.
 * <p>
 * <b>Nouvelle route :</b> ajouter sa règle ici. Une route sans règle est refusée (403), par prudence.
 */
@Configuration(proxyBeanMethods = false)
public class SecuriteConfig {

    static final String API = "/api/v1/macert";
    static final String SOURCE_S2 = "ms-certification-dm-ia";

    /** L'annuaire vient de la table des référents (T28, {@code AnnuaireReferentsBase}). */
    @Bean
    ConvertisseurJeton convertisseurJeton(AnnuaireReferents annuaire) {
        return new ConvertisseurJeton(annuaire);
    }

    @Bean
    @Order(1)
    SecurityFilterChain chainePublique(HttpSecurity http) throws Exception {
        http.securityMatcher("/actuator/health", "/actuator/health/**", "/actuator/info", "/actuator/prometheus",
                        "/docs", "/docs/**", "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                .authorizeHttpRequests(a -> a.anyRequest().permitAll())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable);
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain chaineApi(HttpSecurity http, ObjectMapper mapper, ConvertisseurJeton convertisseur) throws Exception {
        http.securityMatcher(API + "/**")
                .authorizeHttpRequests(a -> a
                        // Incidents (§9.1)
                        .requestMatchers(POST, API + "/incidents").hasRole(DECLARANT_HOPITAL)
                        // Liste : aussi l'administration, pour la supervision M2 (m2=true imposé par le service)
                        .requestMatchers(GET, API + "/incidents").hasAnyRole(DECLARANT_HOPITAL, ANALYSTE_CERT, SUPER_ADMIN)
                        .requestMatchers(GET, API + "/incidents/*").hasAnyRole(DECLARANT_HOPITAL, ANALYSTE_CERT)
                        .requestMatchers(POST, API + "/incidents/*/assignation", API + "/incidents/*/qualification",
                                API + "/incidents/*/fausse-alerte", API + "/incidents/*/cloture",
                                API + "/incidents/*/recommandations", API + "/incidents/*/audits",
                                API + "/incidents/*/notifications-m2/renvoi").hasRole(ANALYSTE_CERT)
                        .requestMatchers(GET, API + "/incidents/*/audits").hasRole(ANALYSTE_CERT)
                        .requestMatchers(GET, API + "/incidents/*/notifications-m2").hasAnyRole(ANALYSTE_CERT, SUPER_ADMIN)
                        .requestMatchers(API + "/incidents/*/messages", API + "/incidents/*/pieces-jointes")
                        .hasAnyRole(DECLARANT_HOPITAL, ANALYSTE_CERT)
                        .requestMatchers(GET, API + "/pieces-jointes/*").hasAnyRole(DECLARANT_HOPITAL, ANALYSTE_CERT)
                        .requestMatchers(POST, API + "/incidents/*/evenements/*").hasRole(ANALYSTE_CERT)
                        .requestMatchers(DELETE, API + "/incidents/*/evenements/*").hasRole(ANALYSTE_CERT)
                        .requestMatchers(POST, API + "/incidents/*/decisions-s2").access(serviceNomme(SOURCE_S2))
                        // Recommandations (§12)
                        .requestMatchers(GET, API + "/recommandations", API + "/recommandations/*")
                        .hasAnyRole(REFERENT, DECLARANT_HOPITAL, ANALYSTE_CERT)
                        .requestMatchers(PATCH, API + "/recommandations/*").hasRole(ANALYSTE_CERT)
                        .requestMatchers(POST, API + "/recommandations/*/confirmation").hasAnyRole(REFERENT, DECLARANT_HOPITAL)
                        // Porte commune (§11) : la liste des sources autorisées est vérifiée par le service (T10)
                        .requestMatchers(POST, API + "/evenements").hasRole(SERVICE)
                        .requestMatchers(GET, API + "/evenements").hasRole(ANALYSTE_CERT)
                        .requestMatchers(GET, API + "/evenements/*").hasAnyRole(ANALYSTE_CERT, SERVICE)
                        // Référentiels, indicateurs, administration
                        .requestMatchers(GET, API + "/referentiels").authenticated()
                        // Profil du jeton pour le front (T29, ajout v2.4)
                        .requestMatchers(GET, API + "/moi").authenticated()
                        // Fenêtre « Assigner » : analystes actifs lus chez G1 (D23, ajout v2.4)
                        .requestMatchers(GET, API + "/analystes").hasRole(ANALYSTE_CERT)
                        // Supervision du Health Data Hub (§9.9, D22) : scope de service, pas un rôle
                        .requestMatchers(GET, API + "/stats").hasAuthority(Autorites.SCOPE_STATS)
                        .requestMatchers(GET, API + "/indicateurs/rapport.pdf").hasAnyRole(ANALYSTE_CERT, SUPER_ADMIN)
                        .requestMatchers(GET, API + "/indicateurs").hasAnyRole(ANALYSTE_CERT, SUPER_ADMIN, DECLARANT_HOPITAL)
                        .requestMatchers(GET, API + "/admin/referents", API + "/admin/sources").hasRole(SUPER_ADMIN)
                        .requestMatchers(POST, API + "/admin/referents").hasRole(SUPER_ADMIN)
                        .requestMatchers(DELETE, API + "/admin/referents/*").hasRole(SUPER_ADMIN)
                        .requestMatchers(PUT, API + "/admin/sources/*").hasRole(SUPER_ADMIN)
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(convertisseur))
                        .authenticationEntryPoint(entree401(mapper))
                        .accessDeniedHandler(refus403(mapper)))
                .exceptionHandling(e -> e.authenticationEntryPoint(entree401(mapper)).accessDeniedHandler(refus403(mapper)))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable);
        return http.build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain chaineReste(HttpSecurity http, ObjectMapper mapper) throws Exception {
        http.authorizeHttpRequests(a -> a.requestMatchers("/error").permitAll().anyRequest().denyAll())
                .exceptionHandling(e -> e.authenticationEntryPoint(entree401(mapper)).accessDeniedHandler(refus403(mapper)))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable);
        return http.build();
    }

    /** Jeton système d'un service précis : {@code ROLE_SERVICE} et {@code sub} égal au nom attendu (§10.5). */
    static AuthorizationManager<RequestAuthorizationContext> serviceNomme(String nomService) {
        return (authentification, contexte) -> {
            var a = authentification.get();
            boolean ok = a instanceof AuthentificationMacert m && m.getUtilisateur().service()
                    && nomService.equals(m.getUtilisateur().sub());
            return new AuthorizationDecision(ok);
        };
    }

    /** 401 : sémantique Bearer standard (WWW-Authenticate) et corps d'erreur commun. */
    private static AuthenticationEntryPoint entree401(ObjectMapper mapper) {
        BearerTokenAuthenticationEntryPoint bearer = new BearerTokenAuthenticationEntryPoint();
        return (requete, reponse, exception) -> {
            bearer.commence(requete, reponse, exception);
            Erreurs.ecrire(reponse, mapper, Erreurs.corps(CodeErreur.UNAUTHENTICATED,
                    "Jeton absent, expiré ou invalide (audience, émetteur ou signature).", requete, List.of()));
        };
    }

    /** 403 : rôle insuffisant pour la route ; la tentative est journalisée sans donnée personnelle. */
    private static AccessDeniedHandler refus403(ObjectMapper mapper) {
        return (requete, reponse, exception) -> Erreurs.ecrire(reponse, mapper, Erreurs.corps(CodeErreur.FORBIDDEN,
                "Votre rôle ne permet pas cette action.", requete, List.of()));
    }
}
