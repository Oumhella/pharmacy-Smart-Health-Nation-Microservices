package com.g4.mscertificationdmia.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class S2JwtConverterTest {

    private final S2JwtConverter converter = new S2JwtConverter(
            new RoleMapper(new RolesProperties("CHERCHEUR", "AGENT_AGENCE", "MEMBRE_COMITE_CERT", "ANALYSTE_CERT")));

    private static Jwt.Builder jwt() {
        return Jwt.withTokenValue("t").header("alg", "RS256").issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
    }

    @Test
    void userTokenGivesMappedRolesAndUidAsName() {
        var auth = converter.convert(jwt().subject("u-1").claim("uid", "u-1")
                .claim("roles", List.of("MEMBRE_COMITE_CERT", "MEDECIN")).build());
        assertThat(auth.getName()).isEqualTo("u-1");
        assertThat(auth.getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_MEMBRE_COMITE");
        assertThat(SecurityConfig.userOrServiceToken(jwt().claim("uid", "u-1").build()).hasErrors()).isFalse();
    }

    @Test
    void serviceTokenGivesRoleServiceScopesAndSubAsName() {
        Jwt token = jwt().subject("ms-entrepot-omop").claim("scope", "stats.read other").build();
        var auth = converter.convert(token);
        assertThat(auth.getName()).isEqualTo("ms-entrepot-omop");
        assertThat(auth.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_SERVICE", "SCOPE_stats.read", "SCOPE_other");
        assertThat(S2JwtConverter.isServiceToken(token)).isTrue();
        assertThat(SecurityConfig.userOrServiceToken(token).hasErrors()).isFalse();
    }

    @Test
    void aTokenWithRolesButNoUidIsRejected() {
        Jwt suspicious = jwt().subject("someone").claim("roles", List.of("MEMBRE_COMITE_CERT")).build();
        assertThat(S2JwtConverter.isServiceToken(suspicious)).isFalse();
        assertThat(SecurityConfig.userOrServiceToken(suspicious).hasErrors()).isTrue();
    }
}
