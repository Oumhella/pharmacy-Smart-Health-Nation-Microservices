package com.g4.macertsoc.securite;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Règles d'accès par route (§9.1) et lecture du jeton. Une route permise ne doit répondre ni 401 ni 403 : le
 * vrai contrôleur répond ensuite selon les données (200, 400, 404...). Le contrôleur « attrape-tout » des routes
 * d'essai renvoie l'utilisateur lu dans le jeton.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({JetonsDeTest.class, RoutesEssai.class, ReglesAccesTest.AttrapeTout.class})
class ReglesAccesTest {

    private static final String API = "/api/v1/macert";

    @RestController
    static class AttrapeTout {
        @RequestMapping(RoutesEssai.ESSAI + "/**")
        Map<String, Object> repondre(UtilisateurCourant u) {
            return Map.of("uid", String.valueOf(u.uid()), "sub", u.sub(), "referent", u.estReferent(),
                    "etablissement_actif", String.valueOf(u.etablissementActif()));
        }
    }

    @Autowired
    MockMvc mvc;

    private ResultActions appel(HttpMethod methode, String route, String jeton) throws Exception {
        var requete = request(methode, API + route);
        if (jeton != null) {
            requete.header("Authorization", "Bearer " + jeton);
        }
        if (methode == HttpMethod.POST) {
            requete.header("Idempotency-Key", UUID.randomUUID().toString());
        }
        return mvc.perform(requete);
    }

    /** 200 = « permis » : la sécurité laisse passer (ni 401 ni 403) ; sinon le statut exact est attendu. */
    private void attendu(HttpMethod methode, String route, String jeton, int statut) throws Exception {
        if (statut == 200) {
            appel(methode, route, jeton).andExpect(r -> {
                int recu = r.getResponse().getStatus();
                if (recu == 401 || recu == 403) {
                    throw new AssertionError(methode + " " + route + " avec « " + jeton + " » : " + recu
                            + " alors que la route est permise");
                }
            });
        } else {
            appel(methode, route, jeton).andExpect(status().is(statut));
        }
    }

    @Test
    void sansJetonOuAvecUnJetonInvalide401AuFormatCommun() throws Exception {
        appel(HttpMethod.GET, "/incidents", null)
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("Bearer")))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.path").value(API + "/incidents"))
                .andExpect(jsonPath("$.timestamp").exists());
        attendu(HttpMethod.GET, "/incidents", "jeton-falsifie", 401);
    }

    @Test
    void lesEntetesXActorNeRemplacentJamaisLeJeton() throws Exception {
        mvc.perform(get(API + "/incidents").header("X-Actor-Role", "ANALYSTE_CERT").header("X-User-Id", "2210"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void incidents() throws Exception {
        attendu(HttpMethod.POST, "/incidents", "rssi", 200);
        attendu(HttpMethod.POST, "/incidents", "analyste", 403);
        attendu(HttpMethod.GET, "/incidents", "rssi", 200);
        attendu(HttpMethod.GET, "/incidents", "analyste", 200);
        attendu(HttpMethod.GET, "/incidents/INC-2026-0571", "admin", 403);
        attendu(HttpMethod.GET, "/incidents", "patient", 403);
        attendu(HttpMethod.POST, "/incidents/INC-2026-0571/qualification", "analyste", 200);
        attendu(HttpMethod.POST, "/incidents/INC-2026-0571/qualification", "rssi", 403);
        attendu(HttpMethod.POST, "/incidents/INC-2026-0571/cloture", "rssi", 403);
        attendu(HttpMethod.POST, "/incidents/INC-2026-0571/messages", "rssi", 200);
        attendu(HttpMethod.GET, "/incidents/INC-2026-0571/audits", "rssi", 403);
        attendu(HttpMethod.DELETE, "/incidents/INC-2026-0571/evenements/EVT-1", "analyste", 200);
    }

    @Test
    void notificationsM2LisiblesParLAdministrateurSansPouvoirRelancer() throws Exception {
        attendu(HttpMethod.GET, "/incidents/INC-2026-0590/notifications-m2", "admin", 200);
        attendu(HttpMethod.POST, "/incidents/INC-2026-0590/notifications-m2/renvoi", "admin", 403);
        attendu(HttpMethod.POST, "/incidents/INC-2026-0590/notifications-m2/renvoi", "analyste", 200);
    }

    @Test
    void decisionDeS2ReserveeAuJetonDeS2() throws Exception {
        attendu(HttpMethod.POST, "/incidents/INC-2026-0590/decisions-s2", "s2", 200);
        attendu(HttpMethod.POST, "/incidents/INC-2026-0590/decisions-s2", "source", 403);
        attendu(HttpMethod.POST, "/incidents/INC-2026-0590/decisions-s2", "analyste", 403);
    }

    @Test
    void recommandationsEtReferents() throws Exception {
        attendu(HttpMethod.GET, "/recommandations", "referent", 200);
        attendu(HttpMethod.GET, "/recommandations", "rssi", 200);
        attendu(HttpMethod.GET, "/recommandations", "patient", 403);
        attendu(HttpMethod.POST, "/recommandations/REC-2026-0142/confirmation", "referent", 200);
        attendu(HttpMethod.POST, "/recommandations/REC-2026-0142/confirmation", "analyste", 403);
        attendu(HttpMethod.PATCH, "/recommandations/REC-2026-0142", "analyste", 200);
        attendu(HttpMethod.PATCH, "/recommandations/REC-2026-0142", "referent", 403);
    }

    @Test
    void porteCommuneReserveeAuxJetonsSysteme() throws Exception {
        attendu(HttpMethod.POST, "/evenements", "source", 200);
        attendu(HttpMethod.POST, "/evenements", "analyste", 403);
        attendu(HttpMethod.GET, "/evenements", "analyste", 200);
        attendu(HttpMethod.GET, "/evenements", "source", 403);
        attendu(HttpMethod.GET, "/evenements/EVT-2026-11870", "source", 200);
    }

    @Test
    void referentielsIndicateursEtAdministration() throws Exception {
        attendu(HttpMethod.GET, "/referentiels", "patient", 200);
        attendu(HttpMethod.GET, "/referentiels", "source", 200);
        attendu(HttpMethod.GET, "/analystes", "analyste", 200);
        attendu(HttpMethod.GET, "/analystes", "rssi", 403);
        attendu(HttpMethod.GET, "/analystes", "admin", 403);
        attendu(HttpMethod.GET, "/indicateurs", "rssi", 200);
        attendu(HttpMethod.GET, "/indicateurs/rapport.pdf", "rssi", 403);
        attendu(HttpMethod.GET, "/indicateurs/rapport.pdf", "admin", 200);
        attendu(HttpMethod.GET, "/admin/referents", "admin", 200);
        attendu(HttpMethod.POST, "/admin/referents", "analyste", 403);
        attendu(HttpMethod.PUT, "/admin/sources/ms-mdp-clinique", "admin", 200);
    }

    @Test
    void statistiquesReserveesAuScopeStatsRead() throws Exception {
        attendu(HttpMethod.GET, "/stats", "hub", 200);
        attendu(HttpMethod.GET, "/stats", "source", 403);
        attendu(HttpMethod.GET, "/stats", "admin", 403);
        attendu(HttpMethod.GET, "/stats", "analyste", 403);
    }

    @Test
    void routeSansRegleRefusee() throws Exception {
        appel(HttpMethod.GET, "/route-inconnue", "analyste")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void utilisateurCourantLuDansLeJeton() throws Exception {
        appel(HttpMethod.GET, "/essai/moi", "referent")
                .andExpect(jsonPath("$.uid").value("2047"))
                .andExpect(jsonPath("$.referent").value(true));
        appel(HttpMethod.GET, "/essai/moi", "rssi")
                .andExpect(jsonPath("$.etablissement_actif").value("CHU_TETOUAN"));
        appel(HttpMethod.POST, "/essai/moi", "source")
                .andExpect(jsonPath("$.sub").value("ms-ia-fraude"))
                .andExpect(jsonPath("$.uid").value("null"));
    }
}
