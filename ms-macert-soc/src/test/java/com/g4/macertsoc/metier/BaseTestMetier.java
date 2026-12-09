package com.g4.macertsoc.metier;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.macertsoc.securite.JetonsDeTest;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Socle des tests de parcours métier (phase 1) : vraie application (bouchons S1, S2, S4, G1), base H2 propre
 * à ces tests, jetons simulés, horloge pilotable. Un seul contexte Spring est partagé par toutes les classes.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:metier;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "macert.stubs-enabled=true"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({JetonsDeTest.class, BaseTestMetier.HorlogeDeTest.class})
public abstract class BaseTestMetier {

    protected static final String API = "/api/v1/macert";

    /** Horloge fixe que chaque test peut avancer. */
    public static final class HorlogeMutable extends Clock {
        private final AtomicReference<Instant> instant = new AtomicReference<>(Instant.now());

        public void fixer(Instant i) {
            instant.set(i);
        }

        public void avancer(Duration d) {
            instant.updateAndGet(i -> i.plus(d));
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

    @TestConfiguration
    static class HorlogeDeTest {
        @Bean
        @Primary
        HorlogeMutable horlogeDeTest() {
            return new HorlogeMutable();
        }
    }

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected ObjectMapper json;
    @Autowired
    protected HorlogeMutable horloge;

    @BeforeEach
    void horlogeAuPresent() {
        horloge.fixer(Instant.now().truncatedTo(ChronoUnit.SECONDS));
    }

    /* ------------------------------------------------------------------ appels HTTP */

    protected Reponse poster(String route, String jeton, Object corps) throws Exception {
        return appeler(post(API + route), jeton, corps);
    }

    protected Reponse lire(String route, String jeton) throws Exception {
        return appeler(get(API + route), jeton, null);
    }

    protected Reponse modifier(String route, String jeton, Object corps) throws Exception {
        return appeler(patch(API + route), jeton, corps);
    }

    protected Reponse remplacer(String route, String jeton, Object corps) throws Exception {
        return appeler(put(API + route), jeton, corps);
    }

    protected Reponse supprimer(String route, String jeton) throws Exception {
        return appeler(delete(API + route), jeton, null);
    }

    protected Reponse appeler(MockHttpServletRequestBuilder requete, String jeton, Object corps) throws Exception {
        requete.header("Authorization", "Bearer " + jeton).header("Idempotency-Key", UUID.randomUUID().toString());
        if (corps != null) {
            requete.contentType(MediaType.APPLICATION_JSON)
                    .content(corps instanceof String s ? s : json.writeValueAsString(corps));
        }
        return new Reponse(mvc.perform(requete).andReturn());
    }

    /** Réponse lue : statut, JSON, octets. */
    protected final class Reponse {
        public final MvcResult resultat;

        Reponse(MvcResult resultat) {
            this.resultat = resultat;
        }

        public int statut() {
            return resultat.getResponse().getStatus();
        }

        public JsonNode corps() throws Exception {
            String texte = resultat.getResponse().getContentAsString(StandardCharsets.UTF_8);
            return texte.isEmpty() ? json.nullNode() : json.readTree(texte);
        }

        public String texte(String champ) throws Exception {
            JsonNode n = corps().at(champ.startsWith("/") ? champ : "/" + champ);
            return n.isMissingNode() || n.isNull() ? null : n.asText();
        }

        public String code() throws Exception {
            return texte("code");
        }

        public byte[] octets() {
            return resultat.getResponse().getContentAsByteArray();
        }

        @Override
        public String toString() {
            try {
                return statut() + " " + resultat.getResponse().getContentAsString(StandardCharsets.UTF_8);
            } catch (Exception e) {
                return String.valueOf(statut());
            }
        }
    }

    /* ------------------------------------------------------------------ parcours courants */

    /** Déclaration par le RSSI du CHU de Tétouan ; renvoie le numéro. */
    protected String declarer(String type, String gravite, String iaId) throws Exception {
        String corps = "{\"type\":\"" + type + "\",\"titre\":\"Incident de test\",\"description\":\"Postes chiffrés\","
                + "\"date_detection\":\"" + horloge.instant().minusSeconds(600) + "\",\"gravite_estimee\":\"" + gravite + "\""
                + (iaId == null ? "" : ",\"ia_id\":\"" + iaId + "\"") + "}";
        Reponse r = poster("/incidents", "rssi", corps);
        if (r.statut() != 201) {
            throw new AssertionError("Déclaration refusée : " + r);
        }
        return r.texte("numero");
    }

    protected void qualifier(String numero, String type, String gravite, String iaId) throws Exception {
        String corps = "{\"type\":\"" + type + "\",\"gravite\":\"" + gravite + "\""
                + (iaId == null ? "" : ",\"ia_id\":\"" + iaId + "\",\"certificat_id\":\"CERT-IA-2026-014\"")
                + ",\"justification\":\"Confirmé par l'analyste\"}";
        Reponse r = poster("/incidents/" + numero + "/qualification", "analyste", corps);
        if (r.statut() != 200) {
            throw new AssertionError("Qualification refusée : " + r);
        }
    }

    protected String statutDe(String numero) throws Exception {
        return lire("/incidents/" + numero, "analyste").texte("statut");
    }

    protected static String nouvelUid() {
        return String.valueOf(10_000 + (int) (Math.random() * 80_000));
    }
}
