package com.g4.msaigrc.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlatformJwtAuthenticationConverterTest {
    private final PlatformJwtAuthenticationConverter converter = new PlatformJwtAuthenticationConverter();

    @Test
    void mapsSupportedRoleClaimsAndUsesUidAsPrincipalName() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("subject-1")
                .claim("uid", "account-42")
                .claim("roles", List.of("CHERCHEUR", "UNKNOWN_ROLE"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();

        var authentication = converter.convert(jwt);

        assertThat(authentication.getName()).isEqualTo("account-42");
        assertThat(authentication.getAuthorities())
                .contains(new SimpleGrantedAuthority("ROLE_CHERCHEUR"))
                .doesNotContain(new SimpleGrantedAuthority("ROLE_UNKNOWN_ROLE"));
    }

    @Test
    void rejectsJwtWithoutRequiredUidClaim() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("subject-1")
                .claim("roles", List.of("CHERCHEUR"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build();

        assertThatThrownBy(() -> converter.convert(jwt))
                .isInstanceOf(OAuth2AuthenticationException.class);
    }
}
