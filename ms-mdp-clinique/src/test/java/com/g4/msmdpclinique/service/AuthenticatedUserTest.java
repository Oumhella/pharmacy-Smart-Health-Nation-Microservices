package com.g4.msmdpclinique.service;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AuthenticatedUserTest {

    private static Jwt.Builder jwt() {
        return Jwt.withTokenValue("t").header("alg", "RS256").subject("someone@example.ma");
    }

    @Test
    void aDoctorIsJournalledByUidAndMatchedByInpe() {
        AuthenticatedUser user = AuthenticatedUser.from(jwt().claim("uid", "7").claim("inpe", "INPE000000007")
                .claim("roles", List.of("MEDECIN")).claim("etablissement_actif", "CHU-RAB-01").build(), "10.0.0.1");

        assertThat(user.auditIdentity()).isEqualTo("7");
        assertThat(user.inpe()).isEqualTo("INPE000000007");
        assertThat(user.etablissement()).isEqualTo("CHU-RAB-01");
        assertThat(user.isPractitioner("INPE000000007")).isTrue();
        assertThat(user.isPractitioner("INPE000000008")).isFalse();
    }

    @Test
    void aNumericUidIsJournalledAsText() {
        AuthenticatedUser user = AuthenticatedUser.from(
                jwt().claim("uid", 42L).claim("roles", List.of("RECEPTIONNISTE")).build(), "10.0.0.1");

        assertThat(user.auditIdentity()).isEqualTo("42");
        assertThat(user.matrixRoles()).containsExactly("RECEPTIONNISTE");
        assertThat(user.etablissement()).isNull();
    }

    @Test
    void withoutAValidInpeNobodyMatchesAnyDoctorNotEvenAMissingOne() {
        for (AuthenticatedUser user : List.of(
                AuthenticatedUser.from(jwt().claim("uid", "7").build(), "10.0.0.1"),
                AuthenticatedUser.from(jwt().claim("uid", "7").claim("inpe", "INPE-000007").build(), "10.0.0.1"))) {
            assertThat(user.inpe()).isNull();
            assertThat(user.isPractitioner(null)).isFalse();
            assertThat(user.isPractitioner("INPE-000007")).isFalse();
        }
    }

    @Test
    void aPatientCarriesTheirIns() {
        AuthenticatedUser user = AuthenticatedUser.from(jwt().claim("uid", "3")
                .claim("roles", List.of("PATIENT")).claim("ins", "INS-0000000001").build(), "10.0.0.1");

        assertThat(user.ins()).isEqualTo("INS-0000000001");
    }

    @Test
    void aMachineTokenIsASystemJournalledByItsSubject() {
        AuthenticatedUser user = AuthenticatedUser.from(jwt().subject("ms-macert-soc").build(), "10.0.0.1");

        assertThat(user.type()).isEqualTo("system");
        assertThat(user.auditIdentity()).isEqualTo("ms-macert-soc");
        assertThat(user.firstRole()).isNull();
        assertThat(user.isService("ms-macert-soc")).isTrue();
    }

    @Test
    void aUserNamedLikeAServiceIsNotThatService() {
        AuthenticatedUser user = AuthenticatedUser.from(
                jwt().subject("ms-macert-soc").claim("uid", "5").build(), "10.0.0.1");

        assertThat(user.isService("ms-macert-soc")).isFalse();
    }
}
