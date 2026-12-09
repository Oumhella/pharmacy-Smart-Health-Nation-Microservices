package com.g3.msrecherche.controller;

import com.g3.msrecherche.config.CorsConfig;
import com.g3.msrecherche.config.RechercheProperties;
import com.g3.msrecherche.config.SecurityConfig;
import com.g3.msrecherche.dto.cohorte.Effectif;
import com.g3.msrecherche.dto.cohorte.StatistiquesCohorteResponse;
import com.g3.msrecherche.exception.BusinessException;
import com.g3.msrecherche.exception.GlobalExceptionHandler;
import com.g3.msrecherche.service.CohorteService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CohorteController.class)
@Import({SecurityConfig.class, CorsConfig.class, GlobalExceptionHandler.class})
@EnableConfigurationProperties(RechercheProperties.class)
class CohorteControllerTest {

    private static final String URL = "/api/v1/recherche/projects/1/cohort/stats";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CohorteService service;

    private static RequestPostProcessor utilisateur(String sub, String role) {
        return jwt().jwt(token -> token.subject(sub)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    @Test
    void leChercheurObtientLesStatistiques() throws Exception {
        when(service.statistiques(1L, "chercheur-1", false)).thenReturn(new StatistiquesCohorteResponse(
                1L, null, 7, List.of(new Effectif("FES", 7)), List.of(), List.of(), Instant.now()));

        mvc.perform(get(URL).with(utilisateur("chercheur-1", "CHERCHEUR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(7))
                .andExpect(jsonPath("$.parRegion[0].valeur").value("FES"))
                .andExpect(jsonPath("$.parRegion[0].effectif").value(7));
    }

    @Test
    void leComiteEstReconnuCommeTel() throws Exception {
        mvc.perform(get(URL).with(utilisateur("membre-1", "COMITE_RECHERCHE"))).andExpect(status().isOk());

        verify(service).statistiques(1L, "membre-1", true);
    }

    @Test
    void unAutreRoleEstRefuse() throws Exception {
        mvc.perform(get(URL).with(utilisateur("medecin-1", "MEDECIN"))).andExpect(status().isForbidden());

        verifyNoInteractions(service);
    }

    @Test
    void sansJetonRefuse() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }

    @Test
    void leProjetDUnAutreChercheurDonne403() throws Exception {
        when(service.statistiques(1L, "chercheur-2", false)).thenThrow(new AccessDeniedException("refus"));

        mvc.perform(get(URL).with(utilisateur("chercheur-2", "CHERCHEUR")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void unPerimetreNonRenseigneDonne409() throws Exception {
        when(service.statistiques(1L, "chercheur-1", false))
                .thenThrow(new BusinessException("Le périmètre structuré du projet 1 n'est pas renseigné"));

        mvc.perform(get(URL).with(utilisateur("chercheur-1", "CHERCHEUR")))
                .andExpect(status().isConflict());
    }

    @Test
    void unEntrepotIndisponibleDonne503() throws Exception {
        when(service.statistiques(1L, "chercheur-1", false))
                .thenThrow(new CannotGetJdbcConnectionException("Connexion refusée"));

        mvc.perform(get(URL).with(utilisateur("chercheur-1", "CHERCHEUR")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("UNAVAILABLE"));
    }
}
