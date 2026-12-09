package com.g4.mscertificationdmia.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RoleMapperTest {

    @Test
    void mapsGroupeDRolesIncludingMultiValuedTokens() {
        var props = new RolesProperties("CHERCHEUR", "AGENT_AGENCE", "MEMBRE_COMITE_CERT", "ANALYSTE_CERT");
        var mapper = new RoleMapper(props);

        var authorities = mapper.toAuthorities(
                List.of("MEDECIN", "MEMBRE_COMITE_CERT", "CHERCHEUR", "AGENT_AGENCE", "ANALYSTE_CERT"));

        assertThat(authorities)
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder(
                        "ROLE_MEMBRE_COMITE",
                        "ROLE_CHERCHEUR",
                        "ROLE_AGENT_AGENCE",
                        "ROLE_ANALYSTE_CERT");
    }
}
