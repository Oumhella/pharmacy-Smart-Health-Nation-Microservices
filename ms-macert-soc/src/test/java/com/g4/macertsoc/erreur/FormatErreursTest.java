package com.g4.macertsoc.erreur;

import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.pagination.PageReponse;
import com.g4.macertsoc.pagination.Pagination;
import com.g4.macertsoc.securite.JetonsDeTest;
import com.g4.macertsoc.securite.RoutesEssai;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** §8.3, §8.4, §15 : format d'erreur commun, champs inconnus refusés, snake_case, pagination. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({JetonsDeTest.class, RoutesEssai.class, FormatErreursTest.ControleurDeTest.class})
class FormatErreursTest {

    record Declaration(@NotBlank String titre, @NotNull Gravite graviteEstimee, Instant dateDetection) {
    }

    @RestController
    static class ControleurDeTest {

        @PostMapping("/api/v1/macert/essai/incidents")
        @ResponseStatus(HttpStatus.CREATED)
        Declaration declarer(@Valid @RequestBody Declaration d) {
            return d;
        }

        @GetMapping("/api/v1/macert/essai/referentiels")
        PageReponse<String> cas(@RequestParam String cas, @RequestParam(required = false) Integer page,
                                @RequestParam(required = false) Integer size) {
            switch (cas) {
                case "transition" -> throw new ApiException(CodeErreur.TRANSITION_INTERDITE, "Déjà qualifié.");
                case "version" -> throw new ObjectOptimisticLockingFailureException("Incident", "INC-2026-0571");
                case "panne" -> throw new IllegalStateException("détail interne secret");
                default -> {
                    var p = Pagination.requete(page, size);
                    return PageReponse.de(new PageImpl<>(List.of("a", "b"), p, 57));
                }
            }
        }
    }

    @Autowired
    MockMvc mvc;

    private org.springframework.test.web.servlet.ResultActions declarer(String json) throws Exception {
        return mvc.perform(post("/api/v1/macert/essai/incidents").header("Authorization", "Bearer rssi")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void requeteValideEnSnakeCase() throws Exception {
        declarer("{\"titre\":\"Postes chiffrés\",\"gravite_estimee\":\"GRAVE\",\"date_detection\":\"2026-12-03T03:12:00Z\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.gravite_estimee").value("GRAVE"))
                .andExpect(jsonPath("$.date_detection").value("2026-12-03T03:12:00Z"));
    }

    @Test
    void champInconnuRefuse() throws Exception {
        declarer("{\"titre\":\"x\",\"gravite_estimee\":\"GRAVE\",\"patient\":\"Ali\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details[0].field").value("patient"))
                .andExpect(jsonPath("$.details[0].message").value("Champ inconnu."));
    }

    @Test
    void valeurHorsListeRefusee() throws Exception {
        declarer("{\"titre\":\"x\",\"gravite_estimee\":\"grave\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("gravite_estimee"))
                .andExpect(jsonPath("$.details[0].message").value(containsString("FAIBLE, MOYEN, GRAVE, CRITIQUE")));
    }

    @Test
    void champObligatoireManquant() throws Exception {
        declarer("{\"gravite_estimee\":\"GRAVE\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.details[0].field").value("titre"))
                .andExpect(jsonPath("$.path").value("/api/v1/macert/essai/incidents"));
    }

    @Test
    void corpsIllisible() throws Exception {
        declarer("{pas du json").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    private org.springframework.test.web.servlet.ResultActions cas(String cas, String suite) throws Exception {
        return mvc.perform(get("/api/v1/macert/essai/referentiels?cas=" + cas + suite).header("Authorization", "Bearer analyste"));
    }

    @Test
    void erreurMetier422() throws Exception {
        cas("transition", "").andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TRANSITION_INTERDITE"))
                .andExpect(jsonPath("$.message").value("Déjà qualifié."))
                .andExpect(jsonPath("$.details").isEmpty());
    }

    @Test
    void verrouOptimiste409ConflitVersion() throws Exception {
        cas("version", "").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLIT_VERSION"));
    }

    @Test
    void erreurInattendueSansDetailInterne() throws Exception {
        cas("panne", "").andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("ERREUR_INTERNE"))
                .andExpect(jsonPath("$.message").value(not(containsString("secret"))));
    }

    @Test
    void pageAuFormatCommun() throws Exception {
        cas("page", "&page=2&size=2").andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.total").value(57));
    }

    @Test
    void paginationHorsBornesRefusee() throws Exception {
        cas("page", "&page=-1&size=500").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.length()").value(2));
    }

    @Test
    void parametreObligatoireManquant() throws Exception {
        mvc.perform(get("/api/v1/macert/essai/referentiels").header("Authorization", "Bearer analyste"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details[0].field").value("cas"));
    }
}
