package com.g4.macertsoc.securite;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Jetons G1 simulés : le décodeur remplace la vérification JWKS, mais tout le reste de la chaîne
 * (conversion des claims, rôles, référents, règles par route) est le vrai code.
 * Usage : {@code header("Authorization", "Bearer analyste")}.
 */
@TestConfiguration
public class JetonsDeTest {

    /** Jetons du socle (phase 0). */
    private static final Map<String, Map<String, Object>> JETONS_SOCLE = Map.of(
            "analyste", Map.of("sub", "salma.benali@macert-sante.ma", "uid", "2210", "roles", List.of("ANALYSTE_CERT")),
            "rssi", Map.of("sub", "y.idrissi@chu-tetouan.ma", "uid", "1187", "roles", List.of("DECLARANT_HOPITAL"),
                    "etablissements", List.of("CHU_TETOUAN", "CHU_FES"), "etablissement_actif", "CHU_TETOUAN"),
            "referent", Map.of("sub", "k.alaoui@identite.sante.ma", "uid", "2047", "roles", List.of("AGENT_AGENCE")),
            "admin", Map.of("sub", "n.elmansouri@macert-sante.ma", "uid", "1001", "roles", List.of("SUPER_ADMIN")),
            "patient", Map.of("sub", "patient@exemple.ma", "uid", "9001", "roles", List.of("PATIENT")),
            "s2", Map.of("sub", "ms-certification-dm-ia"),
            "source", Map.of("sub", "ms-ia-fraude"),
            "hub", Map.of("sub", "entrepot-omop", "scope", "stats.read"));

    /** Jetons des parcours métier (phase 1) : autre établissement, autre analyste, autres sources. */
    private static final Map<String, Map<String, Object>> JETONS_METIER = Map.of(
            "rssi-fes", Map.of("sub", "n.amrani@chu-fes.ma", "uid", "1190", "roles", List.of("DECLARANT_HOPITAL"),
                    "etablissements", List.of("CHU_FES"), "etablissement_actif", "CHU_FES"),
            "analyste2", Map.of("sub", "o.chraibi@macert-sante.ma", "uid", "2215", "roles", List.of("ANALYSTE_CERT")),
            "source-identite", Map.of("sub", "ms-identite-ins"),
            "source-citoyen", Map.of("sub", "ms-citizen-multilingual"),
            "source-inconnue", Map.of("sub", "ms-inconnu"));

    static final Map<String, Map<String, Object>> JETONS = fusion();

    private static Map<String, Map<String, Object>> fusion() {
        Map<String, Map<String, Object>> tous = new java.util.HashMap<>(JETONS_SOCLE);
        tous.putAll(JETONS_METIER);
        return Map.copyOf(tous);
    }

    @Bean
    JwtDecoder jwtDecoderDeTest() {
        return jeton -> {
            Map<String, Object> claims = JETONS.get(jeton);
            if (claims == null) {
                throw new BadJwtException("Jeton inconnu");
            }
            return Jwt.withTokenValue(jeton).header("alg", "RS256").claims(c -> c.putAll(claims))
                    .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300)).build();
        };
    }

    /** Karim (uid 2047) est référent de ms-identite-ins. */
    @Bean
    @Primary
    AnnuaireReferents annuaireDeTest() {
        return uid -> "2047".equals(uid) ? List.of(new ServiceReferent("G1", "ms-identite-ins")) : List.of();
    }
}
