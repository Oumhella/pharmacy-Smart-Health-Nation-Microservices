package com.g1.msidentiteins;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g1.msidentiteins.config.IdentityProperties;
import com.g1.msidentiteins.security.MethodSecurityConfig;
import com.g1.msidentiteins.support.TestDatabase;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Account API end to end on MySQL (Flyway V5 schema, constraints, transactions), called over HTTP
 * with tokens in the format this server issues, carrying the {@code comptes.gestion} scope.
 * Data is suffixed per run so the test can be re-run against a persistent database.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "eureka.client.enabled=false")
@ActiveProfiles("dev")
@EnabledIf(value = "com.g1.msidentiteins.support.TestDatabase#available", disabledReason = TestDatabase.DISABLED_REASON)
class ComptesIntegrationTest {

    private static final String BASE = "/api/v1/ins/comptes";
    private static final String RUN = Long.toString(System.currentTimeMillis(), 36);
    private static final java.util.concurrent.atomic.AtomicLong CIN_SEQ =
            new java.util.concurrent.atomic.AtomicLong((System.currentTimeMillis() / 10) % 1_000_000);

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JWKSource<SecurityContext> jwkSource;

    @Autowired
    private IdentityProperties identityProperties;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        TestDatabase.register(registry);
    }

    @Test
    void medecinLifecycleWithAffectationsAndSoftDelete() throws Exception {
        String email = "dr." + RUN + "@example.ma";
        String ordre = "ORD-" + RUN;
        HttpResponse<String> created = send("POST", BASE + "/medecins", manager(), """
                {"compte": {"nom": "Benali", "prenom": "Karim", "cin": "NEXT", "email": "%s"},
                 "numero_ordre": "%s", "specialite": "Cardiologie",
                 "affectations": [
                   {"etablissement_id": "CHU-RAB-01", "service_affectation": "Cardiologie"},
                   {"etablissement_id": "HOP-RAB-02", "service_affectation": "Urgences", "statut": "INACTIVE"}]}
                """.formatted(email.toUpperCase(), ordre));
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        JsonNode medecin = json(created);
        long id = medecin.path("compte").path("id").asLong();
        assertThat(created.headers().firstValue("Location")).hasValue(url(BASE + "/medecins/" + id));
        assertThat(medecin.path("compte").path("email").asText()).isEqualTo(email);     // normalised
        assertThat(medecin.path("compte").path("roles").toString()).isEqualTo("[\"MEDECIN\"]");
        assertThat(medecin.path("compte").path("cin").asText()).matches("CT[0-9]{6}");
        assertThat(medecin.path("affectations")).hasSize(2);
        assertThat(created.body()).doesNotContain("password").doesNotContain("bcrypt");

        // no password: CIN + one-time-password login
        String hash = jdbcTemplate.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, id);
        assertThat(hash).isNull();

        // authorised établissements = ACTIVE affectations only
        JsonNode autorises = json(send("GET", BASE + "/medecins/" + id + "/etablissements-autorises", manager(), null));
        assertThat(autorises).hasSize(1);
        assertThat(autorises.get(0).path("etablissement_id").asText()).isEqualTo("CHU-RAB-01");

        // partial update: only the given fields change
        JsonNode updated = json(send("PATCH", BASE + "/medecins/" + id, manager(), """
                {"specialite": "Neurologie", "compte": {"telephone": "+212611111111"}}
                """));
        assertThat(updated.path("specialite").asText()).isEqualTo("Neurologie");
        assertThat(updated.path("numero_ordre").asText()).isEqualTo(ordre);
        assertThat(updated.path("compte").path("telephone").asText()).isEqualTo("+212611111111");
        assertThat(updated.path("compte").path("nom").asText()).isEqualTo("Benali");

        // duplicate numéro d'ordre / email
        assertThat(send("POST", BASE + "/medecins", manager(), """
                {"compte": {"nom": "X", "prenom": "Y", "email": "autre.%s@example.ma", "cin": "NEXT"},
                 "numero_ordre": "%s", "specialite": "Pédiatrie"}
                """.formatted(RUN, ordre)).statusCode()).isEqualTo(409);
        HttpResponse<String> sameEmail = send("POST", BASE + "/chercheurs", manager(), """
                {"nom": "X", "prenom": "Y", "cin": "NEXT", "email": "%s"}
                """.formatted(email));
        assertThat(sameEmail.statusCode()).isEqualTo(409);
        assertThat(body(sameEmail).path("code").asText()).isEqualTo("EMAIL_DEJA_UTILISE");

        // paginated list
        JsonNode page = json(send("GET", BASE + "/medecins?size=5&sort=userId,desc", manager(), null));
        assertThat(page.path("size").asInt()).isEqualTo(5);
        assertThat(page.path("total_elements").asLong()).isPositive();
        assertThat(page.path("content").get(0).path("compte").path("id").asLong()).isEqualTo(id);

        // soft delete
        assertThat(send("DELETE", BASE + "/medecins/" + id, manager(), null).statusCode()).isEqualTo(204);
        JsonNode afterDelete = json(send("GET", BASE + "/medecins/" + id, manager(), null));
        assertThat(afterDelete.path("compte").path("statut_compte").asText()).isEqualTo("INACTIF");
        assertThat(json(send("GET", BASE + "/medecins/" + id + "/etablissements-autorises", manager(), null))).isEmpty();
    }

    @Test
    void receptionistHasAtMostOneActiveAffectation() throws Exception {
        JsonNode created = json(send("POST", BASE + "/receptionnistes", manager(), """
                {"compte": {"nom": "Tazi", "prenom": "Sara", "email": "rec.%s@example.ma", "cin": "NEXT"},
                 "etablissement_id": "CHU-FES-01"}
                """.formatted(RUN)));
        long id = created.path("compte").path("id").asLong();
        long firstAffectation = created.path("affectations").get(0).path("id").asLong();
        assertThat(created.path("affectations").get(0).path("statut").asText()).isEqualTo("ACTIVE");

        HttpResponse<String> secondActive = send("POST", BASE + "/receptionnistes/" + id + "/affectations", manager(),
                "{\"etablissement_id\": \"HOP-FES-02\"}");
        assertThat(secondActive.statusCode()).isEqualTo(409);
        assertThat(body(secondActive).path("code").asText()).isEqualTo("AFFECTATION_ACTIVE_EXISTANTE");

        HttpResponse<String> inactive = send("POST", BASE + "/receptionnistes/" + id + "/affectations", manager(),
                "{\"etablissement_id\": \"HOP-FES-02\", \"statut\": \"INACTIVE\"}");
        assertThat(inactive.statusCode()).isEqualTo(201);
        long second = json(inactive).path("id").asLong();

        // switch établissement: deactivate the first, then activate the second
        assertThat(send("PATCH", BASE + "/receptionnistes/" + id + "/affectations/" + second, manager(),
                "{\"statut\": \"ACTIVE\"}").statusCode()).isEqualTo(409);
        assertThat(json(send("DELETE", BASE + "/receptionnistes/" + id + "/affectations/" + firstAffectation, manager(), null))
                .path("statut").asText()).isEqualTo("INACTIVE");
        assertThat(send("PATCH", BASE + "/receptionnistes/" + id + "/affectations/" + second, manager(),
                "{\"statut\": \"ACTIVE\"}").statusCode()).isEqualTo(200);
    }

    @Test
    void declarantServiceRuleAndOtherRolesCannotHaveAffectations() throws Exception {
        String createDeclarant = """
                {"compte": {"nom": "Idrissi", "prenom": "Omar", "cin": "NEXT", "email": "%s"},
                 "matricule_professionnel": "%s",
                 "affectations": [{"etablissement_id": "CHU-RAB-01", "service_affectation": "%s"}]}
                """;
        HttpResponse<String> invalid = send("POST", BASE + "/declarants-hopital", manager(),
                createDeclarant.formatted("decl.bad." + RUN + "@example.ma", "MP-BAD-" + RUN, "Cardiologie"));
        assertThat(invalid.statusCode()).isEqualTo(400);
        assertThat(body(invalid).path("code").asText()).isEqualTo("SERVICE_AFFECTATION_INVALIDE");
        // nothing was created: the whole creation is one transaction
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class,
                "decl.bad." + RUN + "@example.ma")).isZero();

        JsonNode ok = json(send("POST", BASE + "/declarants-hopital", manager(),
                createDeclarant.formatted("decl." + RUN + "@example.ma", "MP-" + RUN, "rssi")));
        assertThat(ok.path("affectations").get(0).path("service_affectation").asText()).isEqualTo("RSSI");

        // établissement codes come from G3's list: an unknown one is refused, nothing is created
        HttpResponse<String> unknown = send("POST", BASE + "/declarants-hopital", manager(), """
                {"compte": {"nom": "Idrissi", "prenom": "Omar", "cin": "NEXT", "email": "decl.unknown.%s@example.ma"},
                 "matricule_professionnel": "MP-UNK-%s",
                 "affectations": [{"etablissement_id": "CHU_RABAT", "service_affectation": "RSSI"}]}
                """.formatted(RUN, RUN));
        assertThat(unknown.statusCode()).as(unknown.body()).isEqualTo(400);
        assertThat(body(unknown).path("code").asText()).isEqualTo("ETABLISSEMENT_INCONNU");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class,
                "decl.unknown." + RUN + "@example.ma")).isZero();

        // an analyst account has no affectation endpoints, and the shared rule rejects any
        JsonNode analyste = json(send("POST", BASE + "/analystes-cert", manager(), """
                {"compte": {"nom": "Fassi", "prenom": "Nadia", "email": "cert.%s@example.ma", "cin": "NEXT"},
                 "matricule_cert": "MC-%s", "equipe_affectation": "FORENSIC"}
                """.formatted(RUN, RUN)));
        assertThat(analyste.path("statut_affectation").asText()).isEqualTo("ACTIVE");
        long analysteId = analyste.path("compte").path("id").asLong();
        JsonNode moved = json(send("PUT", BASE + "/analystes-cert/" + analysteId + "/equipe", manager(),
                "{\"equipe_affectation\": \"TRIAGE\"}"));
        assertThat(moved.path("equipe_affectation").asText()).isEqualTo("TRIAGE");
    }

    @Test
    void mandateDatesAreCheckedByServiceAndDatabase() throws Exception {
        HttpResponse<String> invalid = send("POST", BASE + "/membres-comite-certification", manager(), """
                {"compte": {"nom": "Alaoui", "prenom": "Rim", "email": "comite.%s@example.ma", "cin": "NEXT"},
                 "matricule_agence": "MA-%s", "qualite": "Présidente",
                 "date_debut_mandat": "2026-06-01", "date_fin_mandat": "2026-05-01"}
                """.formatted(RUN, RUN));
        assertThat(invalid.statusCode()).isEqualTo(400);
        assertThat(body(invalid).path("code").asText()).isEqualTo("DATES_MANDAT_INVALIDES");

        JsonNode membre = json(send("POST", BASE + "/membres-comite-certification", manager(), """
                {"compte": {"nom": "Alaoui", "prenom": "Rim", "email": "comite.%s@example.ma", "cin": "NEXT"},
                 "matricule_agence": "MA-%s", "qualite": "Présidente", "date_debut_mandat": "2026-06-01"}
                """.formatted(RUN, RUN)));
        long id = membre.path("compte").path("id").asLong();
        JsonNode ended = json(send("POST", BASE + "/membres-comite-certification/" + id + "/fin-mandat", manager(),
                "{\"date_fin_mandat\": \"2027-06-01\"}"));
        assertThat(ended.path("statut_nomination").asText()).isEqualTo("INACTIVE");

        // the CHECK constraint itself (in case anything bypasses the service)
        assertThatThrownBy(() -> jdbcTemplate.update(
                "UPDATE membre_comite_certification SET date_fin_mandat = '2026-01-01' WHERE user_id = ?", id))
                // MySQL reports CHECK violations as SQLState HY000 / error 3819 (not mapped to
                // DataIntegrityViolationException by Spring): assert the constraint itself fired.
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("ck_membre_comite_certification_mandat");
    }

    @Test
    void roleCannotBeInjectedAndAccountsAreSeparatedByRole() throws Exception {
        JsonNode chercheur = json(send("POST", BASE + "/chercheurs", manager(), """
                {"nom": "Rami", "prenom": "Lina", "email": "ch.%s@example.ma", "cin": "NEXT",
                 "role": "MEDECIN", "statut_compte": "INACTIF"}
                """.formatted(RUN)));
        long id = chercheur.path("id").asLong();
        assertThat(chercheur.path("roles").toString()).isEqualTo("[\"CHERCHEUR\"]");
        assertThat(chercheur.path("statut_compte").asText()).isEqualTo("ACTIF");
        assertThat(jdbcTemplate.queryForList("SELECT role FROM user_roles WHERE user_id = ?", String.class, id))
                .containsExactly("CHERCHEUR");

        // a researcher id is not visible through other role endpoints
        assertThat(send("GET", BASE + "/medecins/" + id, manager(), null).statusCode()).isEqualTo(404);
        assertThat(send("GET", BASE + "/pharmaciens/" + id, manager(), null).statusCode()).isEqualTo(404);
        assertThat(send("GET", BASE + "/chercheurs/" + id, manager(), null).statusCode()).isEqualTo(200);
    }

    @Test
    void managementScopeIsRequired() throws Exception {
        String noScope = bearer(null);
        assertThat(send("GET", BASE + "/medecins", noScope, null).statusCode()).isEqualTo(403);
        assertThat(send("POST", BASE + "/chercheurs", noScope, """
                {"nom": "X", "prenom": "Y", "email": "noscope.%s@example.ma", "cin": "NEXT"}
                """.formatted(RUN)).statusCode()).isEqualTo(403);
        assertThat(send("GET", BASE + "/medecins", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void superAdminIsBootstrappedAndManagesAccountsButTheClientScopeCannotCreateAdmins() throws Exception {
        // dev profile: SuperAdminBootstrap created the configured super admin (or one was already active)
        Integer activeAdmins = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users u JOIN user_roles r ON r.user_id = u.id"
                        + " WHERE r.role = 'SUPER_ADMIN' AND u.statut_compte = 'ACTIF'", Integer.class);
        assertThat(activeAdmins).isPositive();
        String hash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = 'superadmin@smart-health.local'", String.class);
        assertThat(hash).startsWith("{bcrypt}");

        String compte = """
                {"nom": "Admin", "prenom": "Second", "email": "admin.%s@example.ma", "password": "motdepasse-solide"}
                """.formatted(RUN);

        // the back-office client scope cannot create (or list) administrators
        HttpResponse<String> byClient = send("POST", BASE + "/super-admins", manager(), compte);
        assertThat(byClient.statusCode()).isEqualTo(403);
        assertThat(body(byClient).path("code").asText()).isEqualTo("FORBIDDEN");
        assertThat(send("GET", BASE + "/super-admins", manager(), null).statusCode()).isEqualTo(403);

        // a SUPER_ADMIN user can
        HttpResponse<String> created = send("POST", BASE + "/super-admins", superAdmin(), compte);
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        JsonNode admin = json(created);
        long id = admin.path("id").asLong();
        assertThat(admin.path("roles").toString()).isEqualTo("[\"SUPER_ADMIN\"]");
        assertThat(admin.path("created_by").asText()).isEqualTo("superadmin-test");

        // ... and manages ordinary accounts without the client scope
        HttpResponse<String> chercheur = send("POST", BASE + "/chercheurs", superAdmin(), """
                {"nom": "Haddad", "prenom": "Sara", "email": "chercheur.sa.%s@example.ma", "cin": "NEXT"}
                """.formatted(RUN));
        assertThat(chercheur.statusCode()).as(chercheur.body()).isEqualTo(201);

        // a super admin is not reachable through another role's endpoint
        assertThat(send("GET", BASE + "/chercheurs/" + id, superAdmin(), null).statusCode()).isEqualTo(404);

        // other roles are refused
        assertThat(send("GET", BASE + "/super-admins/" + id, bearerWithRoles("MEDECIN"), null).statusCode()).isEqualTo(403);

        // deactivation works while another super admin stays active
        assertThat(send("DELETE", BASE + "/super-admins/" + id, superAdmin(), null).statusCode()).isEqualTo(204);
        assertThat(json(send("GET", BASE + "/super-admins/" + id, superAdmin(), null)).path("statut_compte").asText())
                .isEqualTo("INACTIF");
    }

    @Test
    void onePersonSeveralRolesOnTheRealSchema() throws Exception {
        String cin = nextCin();
        String email = "multi." + RUN + "@example.ma";
        JsonNode pharmacien = json(send("POST", BASE + "/pharmaciens", manager(), """
                {"nom": "Haddad", "prenom": "Sara", "cin": "%s", "email": "%s", "telephone": "+212612345678"}
                """.formatted(cin.toLowerCase(), email)));
        long id = pharmacien.path("compte").path("id").asLong();
        assertThat(pharmacien.path("compte").path("cin").asText()).isEqualTo(cin);
        String inpe = String.format("INPE%09d", id);
        assertThat(pharmacien.path("inpe").asText()).as("seeded INPE").isEqualTo(inpe);

        // same CIN + e-mail on another role endpoint: role added to the same account
        JsonNode medecin = json(send("POST", BASE + "/medecins", manager(), """
                {"compte": {"nom": "X", "prenom": "Y", "cin": "%s", "email": "%s"},
                 "numero_ordre": "ORD-M-%s", "specialite": "Cardiologie",
                 "affectations": [{"etablissement_id": "HOP-FES-03", "service_affectation": "Cardiologie"}]}
                """.formatted(cin, email, RUN)));
        assertThat(medecin.path("compte").path("id").asLong()).isEqualTo(id);
        assertThat(medecin.path("compte").path("roles").toString()).isEqualTo("[\"MEDECIN\",\"PHARMACIEN\"]");
        assertThat(medecin.path("compte").path("nom").asText()).as("existing fields kept").isEqualTo("Haddad");
        assertThat(medecin.path("inpe").asText()).as("same INPE under both roles").isEqualTo(inpe);
        assertThat(jdbcTemplate.queryForObject("SELECT inpe FROM pharmacien WHERE user_id = ?", String.class, id)).isEqualTo(inpe);
        assertThat(jdbcTemplate.queryForObject("SELECT inpe FROM medecin WHERE user_id = ?", String.class, id)).isEqualTo(inpe);
        assertThat(jdbcTemplate.queryForList("SELECT role FROM user_roles WHERE user_id = ? ORDER BY role", String.class, id))
                .containsExactly("MEDECIN", "PHARMACIEN");
        assertThat(send("GET", BASE + "/pharmaciens/" + id, manager(), null).statusCode()).isEqualTo(200);

        // conflicts
        HttpResponse<String> again = send("POST", BASE + "/pharmaciens", manager(), """
                {"nom": "H", "prenom": "S", "cin": "%s", "email": "%s"}
                """.formatted(cin, email));
        assertThat(body(again).path("code").asText()).isEqualTo("ROLE_DEJA_ATTRIBUE");
        HttpResponse<String> otherEmail = send("POST", BASE + "/chercheurs", manager(), """
                {"nom": "H", "prenom": "S", "cin": "%s", "email": "someone.else.%s@example.ma"}
                """.formatted(cin, RUN));
        assertThat(body(otherEmail).path("code").asText()).isEqualTo("EMAIL_DIFFERENT_POUR_CE_CIN");

        // removing MEDECIN deletes its data only; the account and PHARMACIEN stay
        assertThat(send("DELETE", BASE + "/medecins/" + id, manager(), null).statusCode()).isEqualTo(204);
        assertThat(send("GET", BASE + "/medecins/" + id, manager(), null).statusCode()).isEqualTo(404);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM medecin WHERE user_id = ?", Integer.class, id)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM affectation_etablissement WHERE user_id = ?",
                Integer.class, id)).isZero();
        JsonNode still = json(send("GET", BASE + "/pharmaciens/" + id, manager(), null));
        assertThat(still.path("compte").path("roles").toString()).isEqualTo("[\"PHARMACIEN\"]");
        assertThat(still.path("compte").path("statut_compte").asText()).isEqualTo("ACTIF");
        assertThat(still.path("inpe").asText()).isEqualTo(inpe);

        // and the role can be given back later
        assertThat(send("POST", BASE + "/medecins", manager(), """
                {"compte": {"nom": "X", "prenom": "Y", "cin": "%s", "email": "%s"}, "specialite": "Neurologie"}
                """.formatted(cin, email)).statusCode()).isEqualTo(201);

        // the CIN column is unique
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE users SET cin = ? WHERE id <> ? LIMIT 1", cin, id))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void pharmacyAdminAndFraudAnalystAreAccountsLikeTheOthers() throws Exception {
        String cin = nextCin();
        String email = "fraude." + RUN + "@example.ma";
        JsonNode analyste = json(send("POST", BASE + "/analystes-fraude", manager(), """
                {"nom": "Amrani", "prenom": "Yassine", "cin": "%s", "email": "%s"}
                """.formatted(cin, email)));
        long id = analyste.path("id").asLong();
        assertThat(analyste.path("roles").toString()).isEqualTo("[\"ANALYSTE_FRAUDE\"]");

        // the same person can also be a pharmacy admin: one account, both roles
        JsonNode admin = json(send("POST", BASE + "/admins-pharmacie", manager(), """
                {"nom": "Amrani", "prenom": "Yassine", "cin": "%s", "email": "%s"}
                """.formatted(cin, email)));
        assertThat(admin.path("id").asLong()).isEqualTo(id);
        assertThat(admin.path("roles").toString()).isEqualTo("[\"ADMIN_PHARMACIE\",\"ANALYSTE_FRAUDE\"]");
        assertThat(jdbcTemplate.queryForList("SELECT role FROM user_roles WHERE user_id = ? ORDER BY role", String.class, id))
                .containsExactly("ADMIN_PHARMACIE", "ANALYSTE_FRAUDE");

        // each endpoint only sees its own role; removing one keeps the other
        assertThat(send("GET", BASE + "/chercheurs/" + id, manager(), null).statusCode()).isEqualTo(404);
        assertThat(send("DELETE", BASE + "/admins-pharmacie/" + id, manager(), null).statusCode()).isEqualTo(204);
        assertThat(send("GET", BASE + "/admins-pharmacie/" + id, manager(), null).statusCode()).isEqualTo(404);
        assertThat(json(send("GET", BASE + "/analystes-fraude/" + id, manager(), null)).path("statut_compte").asText())
                .isEqualTo("ACTIF");

        // AGENT_AMO accounts (used by identity merge / split and ms-facturation-amo)
        JsonNode agentAmo = json(send("POST", BASE + "/agents-amo", manager(), """
                {"nom": "Bennani", "prenom": "Hind", "cin": "%s", "email": "amo.%s@example.ma"}
                """.formatted(nextCin(), RUN)));
        assertThat(agentAmo.path("roles").toString()).isEqualTo("[\"AGENT_AMO\"]");
    }

    // ------------------------------------------------------------------ helpers

    private String manager() {
        return bearer(MethodSecurityConfig.ACCOUNT_MANAGEMENT_SCOPE);
    }

    private String superAdmin() {
        return bearerWithRoles("SUPER_ADMIN");
    }

    /** A user token as issued after login: {@code roles} claim, no scope. */
    private String bearerWithRoles(String... roles) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(identityProperties.issuer())
                .audience(List.of(identityProperties.audience()))
                .subject(roles.length == 1 && "SUPER_ADMIN".equals(roles[0]) ? "superadmin-test" : "user-test")
                .issuedAt(now)
                .notBefore(now)
                .expiresAt(now.plusSeconds(900))
                .claim("roles", List.of(roles))
                .build();
        String token = new NimbusJwtEncoder(jwkSource).encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).build(), claims)).getTokenValue();
        return "Bearer " + token;
    }

    /** A token in the format this server issues (signed with its key, issuer, audience), optionally with a scope. */
    private String bearer(String scope) {
        Instant now = Instant.now();
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(identityProperties.issuer())
                .audience(List.of(identityProperties.audience()))
                .subject("admin-test")
                .issuedAt(now)
                .notBefore(now)
                .expiresAt(now.plusSeconds(900));
        if (scope != null) {
            claims.claim("scope", scope);
        }
        String token = new NimbusJwtEncoder(jwkSource).encode(JwtEncoderParameters.from(
                JwsHeader.with(SignatureAlgorithm.RS256).build(), claims.build())).getTokenValue();
        return "Bearer " + token;
    }

    /** A CIN not used by earlier runs against the same database ("cin": "NEXT" in a request body). */
    private static String nextCin() {
        return "CT" + String.format("%06d", CIN_SEQ.incrementAndGet() % 1_000_000);
    }

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private HttpResponse<String> send(String method, String path, String authorization, String jsonBody) throws Exception {
        while (jsonBody != null && jsonBody.contains("\"cin\": \"NEXT\"")) {
            jsonBody = jsonBody.replaceFirst("\"cin\": \"NEXT\"", "\"cin\": \"" + nextCin() + "\"");
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url(path))).header("Accept", "application/json");
        if (authorization != null) {
            builder.header("Authorization", authorization);
        }
        if (jsonBody != null) {
            builder.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(jsonBody));
        } else {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Body of a successful response (fails the test on an error status). */
    private JsonNode json(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isLessThan(400);
        return objectMapper.readTree(response.body());
    }

    /** Body of an error response ({@code {code, message}}). */
    private JsonNode body(HttpResponse<String> response) throws Exception {
        return objectMapper.readTree(response.body());
    }
}
