package com.g3.msrecherche.service;

import com.g3.msrecherche.dto.RegistryResponse;
import com.g3.msrecherche.repository.EntrepotOmopRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegistreServiceTest {

    private static final String CODE = "http://snomed.info/sct|44054006";

    @Mock
    private EntrepotOmopRepository entrepot;

    @Mock
    private AuditService auditService;

    private final UsernamePasswordAuthenticationToken authentication =
            new UsernamePasswordAuthenticationToken("chercheur-1", "n/a",
                    List.of(new SimpleGrantedAuthority("ROLE_CHERCHEUR")));

    private RegistreService service() {
        return new RegistreService(entrepot, auditService, new ConfidentialityPolicy(10));
    }

    @Test
    void rechercheUnCodeSnomedEtRenvoieLesEffectifsAgreges() {
        when(entrepot.lignes(contains("condition_source_value = :pathology"), any()))
                .thenReturn(List.of(
                        Map.of("region", "fes", "effectif", 13L),
                        Map.of("region", "rabat", "effectif", 15L)));

        RegistryResponse response = service().consulterRegistre(CODE, authentication);

        assertThat(response.pathologie()).isEqualTo(CODE);
        assertThat(response.indicators()).extracting("label")
                .containsExactly("Effectif total", "Région FES", "Région RABAT");
        assertThat(response.indicators()).extracting("value").containsExactly(28L, 13L, 15L);

        ArgumentCaptor<SqlParameterSource> parameters = ArgumentCaptor.forClass(SqlParameterSource.class);
        verify(entrepot).lignes(contains("condition_source_value = :pathology"), parameters.capture());
        assertThat(parameters.getValue().getValue("pathology")).isEqualTo(CODE);
        verify(auditService).tracer(authentication, "CONSULTATION_REGISTRE", "registres", "codeSNOMED=" + CODE);
    }

    @Test
    void masqueLesEffectifsSousLeSeuilDansLeRegistre() {
        when(entrepot.lignes(contains("condition_source_value = :pathology"), any()))
                .thenReturn(List.of(
                        Map.of("region", "fes", "effectif", 3L),
                        Map.of("region", "rabat", "effectif", 5L)));

        RegistryResponse response = service().consulterRegistre(CODE, authentication);

        assertThat(response.indicators()).extracting("value").containsExactly(null, null, null);
    }

    @Test
    void rejetteUnCodeInvalideAvantInterrogation() {
        assertThatThrownBy(() -> service().consulterRegistre("44054006", authentication))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(entrepot, auditService);
    }

    @Test
    void retourneUneErreurSiLeCodeEstAbsentDuRegistre() {
        when(entrepot.lignes(contains("condition_source_value = :pathology"), any())).thenReturn(List.of());

        assertThatThrownBy(() -> service().consulterRegistre(CODE, authentication))
                .isInstanceOf(com.g3.msrecherche.exception.ResourceNotFoundException.class);
    }
}
