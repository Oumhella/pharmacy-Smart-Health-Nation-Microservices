package ma.smarthealth.g5.discharge.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import java.time.Instant;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class JwtCurrentUserProviderTest {
    final JwtCurrentUserProvider provider = new JwtCurrentUserProvider();
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }
    private void authenticate(List<String> roles, String inpe, String hospital, List<String> hospitals) {
        var builder = Jwt.withTokenValue("test").header("alg", "none").subject("user")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60))
                .claim("uid", "USER").claim("roles", roles).claim("etablissements", hospitals);
        if (inpe != null) builder.claim("inpe", inpe);
        if (hospital != null) builder.claim("etablissement_actif", hospital);
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(builder.build(), List.of()));
    }
    @Test void validG1ClaimsProduceDoctorContext() {
        authenticate(List.of("MEDECIN"), "DOC", "HOSP", List.of("HOSP"));
        assertThat(provider.requireDoctor()).isEqualTo(new CurrentUserContext("USER", "DOC", "HOSP"));
    }
    @Test void unauthenticatedFailsClosed() {
        assertThatThrownBy(provider::requireDoctor).isInstanceOf(InsufficientAuthenticationException.class);
    }
    @Test void receptionistOrMissingOrUnauthorizedClaimsFailClosed() {
        authenticate(List.of("RECEPTIONNISTE"), "DOC", "HOSP", List.of("HOSP"));
        assertThatThrownBy(provider::requireDoctor).isInstanceOf(AccessDeniedException.class);
        authenticate(List.of("MEDECIN"), null, "HOSP", List.of("HOSP"));
        assertThatThrownBy(provider::requireDoctor).isInstanceOf(AccessDeniedException.class);
        authenticate(List.of("MEDECIN"), "DOC", "OTHER", List.of("HOSP"));
        assertThatThrownBy(provider::requireDoctor).isInstanceOf(AccessDeniedException.class);
    }
}
