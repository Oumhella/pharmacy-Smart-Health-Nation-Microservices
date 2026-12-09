package com.g4.macertsoc.securite;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** §5 : rôles, établissement actif, référent (D8) et jetons système lus dans le jeton G1. */
class ConvertisseurJetonTest {

    private final ConvertisseurJeton convertisseur = new ConvertisseurJeton(
            uid -> "2047".equals(uid) ? List.of(new ServiceReferent("G1", "ms-identite-ins")) : List.of());

    private static Jwt jwt(Map<String, Object> claims) {
        return Jwt.withTokenValue("t").header("alg", "RS256").claims(c -> c.putAll(claims))
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).build();
    }

    private static List<String> autorites(AuthentificationMacert a) {
        return a.getAuthorities().stream().map(GrantedAuthority::getAuthority).toList();
    }

    @Test
    void rssiAvecSesEtablissements() {
        var a = (AuthentificationMacert) convertisseur.convert(jwt(Map.of("sub", "y@chu.ma", "uid", "1187",
                "roles", List.of("DECLARANT_HOPITAL"), "etablissements", List.of("CHU_TETOUAN", "CHU_FES"),
                "etablissement_actif", "CHU_TETOUAN")));
        assertThat(autorites(a)).containsExactly("ROLE_DECLARANT_HOPITAL");
        assertThat(a.getUtilisateur().etablissementActif()).isEqualTo("CHU_TETOUAN");
        assertThat(a.getUtilisateur().etablissements()).containsExactly("CHU_TETOUAN", "CHU_FES");
        assertThat(a.getUtilisateur().auteur()).isEqualTo("1187");
        assertThat(a.getName()).isEqualTo("y@chu.ma");
    }

    @Test
    void referentReconnuParSonUid() {
        var a = (AuthentificationMacert) convertisseur.convert(jwt(Map.of("sub", "k@g1.ma", "uid", "2047",
                "roles", List.of("AGENT_AGENCE"))));
        assertThat(autorites(a)).containsExactlyInAnyOrder("ROLE_AGENT_AGENCE", "ROLE_REFERENT");
        assertThat(a.getUtilisateur().estReferentDe("ms-identite-ins")).isTrue();
    }

    @Test
    void jetonSystemeSansUidNiRoles() {
        var a = (AuthentificationMacert) convertisseur.convert(jwt(Map.of("sub", "ms-ia-fraude")));
        assertThat(autorites(a)).containsExactly("ROLE_SERVICE");
        assertThat(a.getUtilisateur().service()).isTrue();
        assertThat(a.getUtilisateur().uid()).isNull();
        assertThat(a.getUtilisateur().auteur()).isEqualTo("ms-ia-fraude");
    }

    @Test
    void roleInconnuIgnoreEtRoleEnChaineAccepte() {
        var a = (AuthentificationMacert) convertisseur.convert(jwt(Map.of("sub", "s@x.ma", "uid", "1",
                "roles", "ANALYSTE_CERT")));
        assertThat(autorites(a)).containsExactly("ROLE_ANALYSTE_CERT");
        var b = (AuthentificationMacert) convertisseur.convert(jwt(Map.of("sub", "s@x.ma", "uid", "1",
                "roles", List.of("ROLE_INVENTE", "SUPER_ADMIN"))));
        assertThat(autorites(b)).containsExactly("ROLE_SUPER_ADMIN");
    }
}
