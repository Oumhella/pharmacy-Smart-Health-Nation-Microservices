package com.g4.macertsoc.idempotence;

import com.g4.macertsoc.correlation.FiltreCorrelation;
import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.erreur.Erreurs;
import com.g4.macertsoc.persistance.depot.CleIdempotenceDepot;
import com.g4.macertsoc.persistance.entite.CleIdempotence;
import com.g4.macertsoc.securite.JetonsDeTest;
import com.g4.macertsoc.securite.RoutesEssai;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** T4 : idempotence ({@code Idempotency-Key + sub}, 409, purge 7 j) et corrélation ({@code X-Correlation-ID}). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({JetonsDeTest.class, RoutesEssai.class, IdempotenceCorrelationT4Test.HorlogeControleeConfig.class,
        IdempotenceCorrelationT4Test.ControleurT4.class})
class IdempotenceCorrelationT4Test {

    private static final Instant T0 = Instant.parse("2026-12-03T10:00:00Z");

    @TestConfiguration
    static class HorlogeControleeConfig {
        private final AtomicReference<Instant> maintenant = new AtomicReference<>(T0);

        @Bean
        @Primary
        HorlogeMutable horlogeTest() {
            return new HorlogeMutable(maintenant);
        }
    }

    static final class HorlogeMutable extends Clock {
        private final AtomicReference<Instant> instant;

        HorlogeMutable(AtomicReference<Instant> instant) {
            this.instant = instant;
        }

        void fixer(Instant nouvelInstant) {
            instant.set(nouvelInstant);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant.get();
        }
    }

    @RestController
    static class ControleurT4 {
        private final AtomicInteger compteurEvenements = new AtomicInteger();
        private final AtomicInteger compteurPieces = new AtomicInteger();
        private final RestClient.Builder restClientBuilder;

        ControleurT4(RestClient.Builder restClientBuilder) {
            this.restClientBuilder = restClientBuilder;
        }

        void reinitialiser() {
            compteurEvenements.set(0);
            compteurPieces.set(0);
        }

        int appelsEvenements() {
            return compteurEvenements.get();
        }

        @PostMapping("/api/v1/macert/essai/evenements")
        @ResponseStatus(HttpStatus.ACCEPTED)
        Map<String, Object> recevoirEvenement(@RequestBody Map<String, Object> corps) {
            if (Boolean.TRUE.equals(corps.get("provoquer_erreur"))) {
                throw new ApiException(CodeErreur.TRANSITION_INTERDITE, "Erreur métier de test");
            }
            int n = compteurEvenements.incrementAndGet();
            return Map.of("appel", n, "source", String.valueOf(corps.get("source")));
        }

        @PostMapping("/api/v1/macert/essai/incidents/{numero}/fausse-alerte")
        Map<String, Object> autrePost(@PathVariable String numero, @RequestBody Map<String, Object> corps) {
            return Map.of("numero", numero, "justification", String.valueOf(corps.get("justification")));
        }

        @PostMapping("/api/v1/macert/essai/incidents/{numero}/pieces-jointes")
        @ResponseStatus(HttpStatus.CREATED)
        Map<String, Object> pieceJointe(@PathVariable String numero, @RequestParam("fichier") MultipartFile fichier) {
            int n = compteurPieces.incrementAndGet();
            return Map.of("id", "PJ-" + numero + "-" + n, "nom", String.valueOf(fichier.getOriginalFilename()));
        }

        @GetMapping("/api/v1/macert/essai/referentiels")
        Map<String, Object> referentiels() {
            return Map.of("ok", true);
        }

        RestClient.Builder restClientBuilder() {
            return restClientBuilder;
        }
    }

    @Autowired
    MockMvc mvc;
    @Autowired
    CleIdempotenceDepot cleDepot;
    @Autowired
    ServiceIdempotence serviceIdempotence;
    @Autowired
    HorlogeMutable horloge;
    @Autowired
    ControleurT4 controleur;

    @BeforeEach
    void preparer() {
        horloge.fixer(T0);
        cleDepot.deleteAll();
        controleur.reinitialiser();
        MDC.clear();
    }

    @Test
    void correlationIdReprisGenereEtNettoye() throws Exception {
        mvc.perform(get("/api/v1/macert/essai/referentiels")
                        .header("Authorization", "Bearer analyste")
                        .header("X-Correlation-ID", "corr-externe-42"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Correlation-ID", "corr-externe-42"));

        // Propagé jusque dans le corps d'erreur 401 (avant authentification)
        mvc.perform(get("/api/v1/macert/incidents")
                        .header("X-Correlation-ID", "corr-401-test"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Correlation-ID", "corr-401-test"))
                .andExpect(jsonPath("$.correlation_id").value("corr-401-test"));

        // Absent ou invalide -> UUID généré et présent dans la réponse
        mvc.perform(get("/api/v1/macert/incidents")
                        .header("X-Correlation-ID", "mauvais\nid"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("X-Correlation-ID", matchesPattern("[0-9a-f-]{36}")))
                .andExpect(jsonPath("$.correlation_id").value(matchesPattern("[0-9a-f-]{36}")));

        assertThat(MDC.get(Erreurs.MDC_CORRELATION)).isNull();
    }

    @Test
    void correlationIdPropageSurAppelsSortantsRestClient() {
        RestClient.Builder builder = controleur.restClientBuilder().clone();
        MockRestServiceServer serveur = MockRestServiceServer.bindTo(builder).build();
        serveur.expect(requestTo("http://s1.local/ia/RADIOSCAN"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(FiltreCorrelation.EN_TETE, "corr-sortant-99"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        MDC.put(Erreurs.MDC_CORRELATION, "corr-sortant-99");
        try {
            builder.build().get().uri("http://s1.local/ia/RADIOSCAN").retrieve().toBodilessEntity();
        } finally {
            MDC.remove(Erreurs.MDC_CORRELATION);
        }
        serveur.verify();
    }

    @Test
    void idempotencyKeyObligatoireSurTousLesPost() throws Exception {
        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"ms-ia-fraude\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.details[0].field").value("Idempotency-Key"));

        // Les GET n'ont pas besoin d'Idempotency-Key
        mvc.perform(get("/api/v1/macert/essai/referentiels")
                        .header("Authorization", "Bearer source"))
                .andExpect(status().isOk());
    }

    @Test
    void rejeuExactRenvoieLaMemeReponseSansReexecuterLeControleur() throws Exception {
        String cle = "evt-" + UUID.randomUUID();
        String corps = "{\"source\":\"ms-ia-fraude\"}";

        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .header("Idempotency-Key", cle)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corps))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.appel").value(1));

        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .header("Idempotency-Key", cle)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corps))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.appel").value(1));

        assertThat(controleur.appelsEvenements()).isEqualTo(1);
    }

    @Test
    void memeCleAvecContenuDifferentRenvoie409ConflitIdempotence() throws Exception {
        String cle = "evt-" + UUID.randomUUID();

        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .header("Idempotency-Key", cle)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"ms-ia-fraude\"}"))
                .andExpect(status().isAccepted());

        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .header("Idempotency-Key", cle)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"ms-ia-fraude\",\"extra\":1}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLIT_IDEMPOTENCE"));

        assertThat(controleur.appelsEvenements()).isEqualTo(1);
    }

    @Test
    void cleIsoleeParSubEtParChemin() throws Exception {
        String cle = "cle-partagee-1";

        // Même clé utilisée par deux appelants différents (sub différent) : pas de conflit
        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .header("Idempotency-Key", cle)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"ms-ia-fraude\"}"))
                .andExpect(status().isAccepted());

        mvc.perform(post("/api/v1/macert/essai/incidents/INC-2026-0590/fausse-alerte")
                        .header("Authorization", "Bearer analyste")
                        .header("Idempotency-Key", cle)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"justification\":\"ok\"}"))
                .andExpect(status().isOk());

        // Même sub (analyste) + même clé sur un autre chemin -> 409 CONFLIT_IDEMPOTENCE
        mvc.perform(post("/api/v1/macert/essai/incidents/INC-2026-0591/fausse-alerte")
                        .header("Authorization", "Bearer analyste")
                        .header("Idempotency-Key", cle)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"justification\":\"ok\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLIT_IDEMPOTENCE"));
    }

    @Test
    void erreurMetierNonMemoriseePermetDeCorrigerEtRenvoyer() throws Exception {
        String cle = "evt-err-" + UUID.randomUUID();

        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .header("Idempotency-Key", cle)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"ms-ia-fraude\",\"provoquer_erreur\":true}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("TRANSITION_INTERDITE"));

        // L'erreur n'a pas verrouillé la clé : une nouvelle requête corrigée aboutit
        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .header("Idempotency-Key", cle)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"ms-ia-fraude\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.appel").value(1));
    }

    @Test
    void idempotenceSurUploadMultipart() throws Exception {
        String cle = "pj-" + UUID.randomUUID();
        MockMultipartFile fichier1 = new MockMultipartFile(
                "fichier", "logs.txt", MediaType.TEXT_PLAIN_VALUE, "ligne1\nligne2".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile fichier1Bis = new MockMultipartFile(
                "fichier", "logs.txt", MediaType.TEXT_PLAIN_VALUE, "ligne1\nligne2".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile fichierDifferent = new MockMultipartFile(
                "fichier", "logs.txt", MediaType.TEXT_PLAIN_VALUE, "autre-contenu".getBytes(StandardCharsets.UTF_8));

        mvc.perform(multipart("/api/v1/macert/essai/incidents/INC-2026-0590/pieces-jointes")
                        .file(fichier1)
                        .header("Authorization", "Bearer rssi")
                        .header("Idempotency-Key", cle))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("PJ-INC-2026-0590-1"));

        // Rejeu identique : même ID retourné
        mvc.perform(multipart("/api/v1/macert/essai/incidents/INC-2026-0590/pieces-jointes")
                        .file(fichier1Bis)
                        .header("Authorization", "Bearer rssi")
                        .header("Idempotency-Key", cle))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("PJ-INC-2026-0590-1"));

        // Contenu différent avec la même clé : 409
        mvc.perform(multipart("/api/v1/macert/essai/incidents/INC-2026-0590/pieces-jointes")
                        .file(fichierDifferent)
                        .header("Authorization", "Bearer rssi")
                        .header("Idempotency-Key", cle))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLIT_IDEMPOTENCE"));
    }

    @Test
    void purgeDesClesApresSeptJours() throws Exception {
        String cleAncienne = "ancienne-7j";
        String cleRecente = "recente-1j";

        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .header("Idempotency-Key", cleAncienne)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"ms-ia-fraude\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.appel").value(1));

        horloge.fixer(T0.plus(6, ChronoUnit.DAYS));
        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .header("Idempotency-Key", cleRecente)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"ms-ia-fraude\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.appel").value(2));

        // À J+7 + 1 s : la première clé est expirée, la seconde reste active
        horloge.fixer(T0.plus(7, ChronoUnit.DAYS).plusSeconds(1));
        long purgees = serviceIdempotence.purgerClesExpirees();
        assertThat(purgees).isEqualTo(1);
        assertThat(cleDepot.findByAppelantSubAndCle("ms-ia-fraude", cleAncienne)).isEmpty();
        assertThat(cleDepot.findByAppelantSubAndCle("ms-ia-fraude", cleRecente)).isPresent();

        // La clé expirée peut être réutilisée pour une nouvelle requête
        mvc.perform(post("/api/v1/macert/essai/evenements")
                        .header("Authorization", "Bearer source")
                        .header("Idempotency-Key", cleAncienne)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"ms-ia-fraude\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.appel").value(3));
    }
}

