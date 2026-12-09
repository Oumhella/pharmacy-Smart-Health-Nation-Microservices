package com.g3.msrecherche.controller;

import com.g3.msrecherche.config.CorsConfig;
import com.g3.msrecherche.config.RechercheProperties;
import com.g3.msrecherche.config.SecurityConfig;
import com.g3.msrecherche.dto.extraction.ExtractionHistoriqueResponse;
import com.g3.msrecherche.dto.extraction.ExtractionResponse;
import com.g3.msrecherche.dto.perimetre.Domaine;
import com.g3.msrecherche.exception.BusinessException;
import com.g3.msrecherche.exception.GlobalExceptionHandler;
import com.g3.msrecherche.service.ExtractionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ExtractionController.class)
@Import({SecurityConfig.class, CorsConfig.class, GlobalExceptionHandler.class})
@EnableConfigurationProperties(RechercheProperties.class)
class ExtractionControllerTest {

    private static final String URL = "/api/v1/recherche/projects/1/extractions";
    private static final String CORPS = "{\"domaine\":\"PERSON\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ExtractionService service;

    private static RequestPostProcessor utilisateur(String sub, String role) {
        return jwt().jwt(token -> token.subject(sub)).authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    private static ExtractionResponse reponse() {
        Map<String, Object> ligne = new LinkedHashMap<>();
        ligne.put("region", "FES");
        ligne.put("person_id", 1);
        return new ExtractionResponse(5L, 1L, Domaine.PERSON, List.of("region", "person_id"), List.of(ligne),
                1, true, 1, Instant.parse("2026-12-06T10:00:00Z"));
    }

    @Test
    void leChercheurExtraitEnJson() throws Exception {
        when(service.extraire(1L, Domaine.PERSON, "chercheur-1")).thenReturn(reponse());

        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(CORPS)
                        .with(utilisateur("chercheur-1", "CHERCHEUR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.extractionId").value(5))
                .andExpect(jsonPath("$.lignes[0].region").value("FES"))
                .andExpect(jsonPath("$.tronquee").value(true));
    }

    @Test
    void leChercheurExtraitEnCsv() throws Exception {
        when(service.extraire(1L, Domaine.PERSON, "chercheur-1")).thenReturn(reponse());

        mvc.perform(post(URL).param("format", "CSV").contentType(MediaType.APPLICATION_JSON).content(CORPS)
                        .with(utilisateur("chercheur-1", "CHERCHEUR")))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", startsWith("text/csv")))
                .andExpect(header().string("Content-Disposition",
                        containsString("projet-1-person-extraction-5.csv")))
                .andExpect(header().string("X-Extraction-Tronquee", "true"))
                .andExpect(content().string(containsString("region,person_id\r\nFES,1\r\n")));
    }

    @Test
    void unFormatInconnuDonne400() throws Exception {
        mvc.perform(post(URL).param("format", "XML").contentType(MediaType.APPLICATION_JSON).content(CORPS)
                        .with(utilisateur("chercheur-1", "CHERCHEUR")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void unDomaineManquantOuInconnuDonne400() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{}")
                        .with(utilisateur("chercheur-1", "CHERCHEUR")))
                .andExpect(status().isBadRequest());
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"domaine\":\"GENOME\"}")
                        .with(utilisateur("chercheur-1", "CHERCHEUR")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void leComiteNePeutPasExtraire() throws Exception {
        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(CORPS)
                        .with(utilisateur("membre-1", "COMITE_RECHERCHE")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void unProjetNonAccepteDonne409() throws Exception {
        when(service.extraire(1L, Domaine.PERSON, "chercheur-1"))
                .thenThrow(new BusinessException("Extraction impossible : le projet 1 n'est pas accepté"));

        mvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(CORPS)
                        .with(utilisateur("chercheur-1", "CHERCHEUR")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE"));
    }

    @Test
    void leComiteConsulteLHistorique() throws Exception {
        when(service.historique(1L, "membre-1", true)).thenReturn(List.of(new ExtractionHistoriqueResponse(
                5L, 1L, "chercheur-1", Domaine.PERSON, 3, false, null, Instant.parse("2026-12-06T10:00:00Z"))));

        mvc.perform(get(URL).with(utilisateur("membre-1", "COMITE_RECHERCHE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].chercheurId").value("chercheur-1"))
                .andExpect(jsonPath("$[0].nbLignes").value(3));
        verify(service).historique(1L, "membre-1", true);
    }
}
