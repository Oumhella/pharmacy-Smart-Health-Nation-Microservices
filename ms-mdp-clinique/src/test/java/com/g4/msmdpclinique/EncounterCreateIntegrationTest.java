package com.g4.msmdpclinique;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.repository.PatientRepository;
import com.g4.msmdpclinique.service.SequenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URI;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The whole write path against a real MongoDB; only the JWT signature is stubbed. */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class EncounterCreateIntegrationTest extends AbstractMongoIntegrationTest {

    private static final String PATH = "/fhir/v1/mdp/Encounter";

    @Autowired MockMvc mvc;
    @Autowired MongoOperations mongo;
    @Autowired PatientRepository patients;
    @Autowired ConsultationRepository consultations;
    @Autowired AuditEventRepository audits;
    @Autowired SequenceService sequences;

    @BeforeEach
    void reset() {
        consultations.deleteAll();
        patients.deleteAll();
        audits.deleteAll();
        mongo.remove(new org.springframework.data.mongodb.core.query.Query(), "counters");
        patients.insert(patient("pat-001", "INS-0000000001",
                new Patient.Insurance("CNSS", "CNSS-1", "actif", null, null, null)));
        patients.insert(patient("pat-002", "INS-0000000002", null));
        consultations.insert(new Consultation("cons-042", "pat-001", "finished", "AMB", null, null, null, null, null,
                null, null, null, null, null, null, null));
    }

    @Test
    void receptionCreatesAnEncounterAndItIsAudited() throws Exception {
        mvc.perform(post(PATH).with(reception()).contentType("application/fhir+json").content(body("pat-001")))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, PATH + "/cons-043"))
                .andExpect(jsonPath("$.resourceType").value("Encounter"))
                .andExpect(jsonPath("$.id").value("cons-043"))
                .andExpect(jsonPath("$.class.code").value("AMB"));

        Consultation stored = consultations.findById("cons-043").orElseThrow();
        assertThat(stored.patientId()).isEqualTo("pat-001");
        assertThat(stored.organization().nom()).isEqualTo("CHU Ibn Sina Rabat");
        assertThat(patients.findById("pat-001").orElseThrow().insurance().numeroBeneficiaire()).isEqualTo("CNSS-1");

        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.id()).isEqualTo("aud-001");
            assertThat(event.action()).isEqualTo("C");
            assertThat(event.outcome()).isEqualTo("0");
            assertThat(event.agent().identity()).isEqualTo("42");
            assertThat(event.agent().role()).isEqualTo("RECEPTIONNISTE");
            assertThat(event.entity())
                    .isEqualTo(new AuditEvent.EntityRef("Consultation", "cons-043", "pat-001"));
        });
    }

    @Test
    void encounterCreationNeverTouchesThePatient() throws Exception {
        Patient before = patients.findById("pat-002").orElseThrow();

        mvc.perform(post(PATH).with(reception()).contentType(MediaType.APPLICATION_JSON).content(body("pat-002")))
                .andExpect(status().isCreated());

        assertThat(patients.findById("pat-002")).contains(before);
    }

    @Test
    void doctorIsForbiddenAndTheRefusalIsAudited() throws Exception {
        mvc.perform(post(PATH).with(token("MEDECIN")).header("X-Correlation-ID", "test-403")
                        .contentType(MediaType.APPLICATION_JSON).content(body("pat-001")))
                .andExpect(status().isForbidden())
                .andExpect(header().string("X-Correlation-ID", "test-403"))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.path").value(PATH))
                .andExpect(jsonPath("$.correlation_id").value("test-403"));

        assertThat(consultations.count()).isEqualTo(1);
        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.reason()).isEqualTo("permission_denied");
            assertThat(event.agent().role()).isEqualTo("MEDECIN");
            assertThat(event.entity()).isEqualTo(new AuditEvent.EntityRef("Consultation", null, "pat-001"));
        });
    }

    @Test
    void machineTokenWithoutRolesIsForbiddenEvenWithAnUnreadableBody() throws Exception {
        mvc.perform(post(PATH).with(jwt().jwt(token -> token.subject("platform-dev-client")))
                        .contentType(MediaType.APPLICATION_JSON).content("not json"))
                .andExpect(status().isForbidden());

        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.agent().type()).isEqualTo("system");
            assertThat(event.entity().patientId()).isNull();
        });
    }

    @Test
    void anEncodedPathDoesNotBypassThePermissionCheck() throws Exception {
        mvc.perform(post(URI.create("/fhir/v1/mdp/%45ncounter")).with(token("MEDECIN"))
                        .contentType(MediaType.APPLICATION_JSON).content(body("pat-001")))
                .andExpect(status().isForbidden());

        assertThat(consultations.count()).isEqualTo(1);
    }

    @Test
    void unknownPatientIs404AndAudited() throws Exception {
        mvc.perform(post(PATH).with(reception()).contentType(MediaType.APPLICATION_JSON).content(body("pat-999")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        assertThat(patients.count()).isEqualTo(2);
        assertThat(consultations.count()).isEqualTo(1);
        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.reason()).isEqualTo("patient_not_found");
        });
    }

    @Test
    void unknownOrganizationAndBrokenJsonAreMalformedRequests() throws Exception {
        mvc.perform(post(PATH).with(reception()).contentType(MediaType.APPLICATION_JSON)
                        .content(body("pat-001").replace("CHU-RAB-01", "NOPE")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        mvc.perform(post(PATH).with(reception()).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

        assertThat(consultations.count()).isEqualTo(1);
        assertThat(audits.count()).isZero();
    }

    @Test
    void noTokenIs401AndTheDevMinterIsOffByDefault() throws Exception {
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(body("pat-001")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(post("/dev/mint-token").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void concurrentIdsAreUniqueAndContinueFromTheHighestStored() {
        List<String> ids = IntStream.range(0, 40).parallel()
                .mapToObj(i -> sequences.nextId("consultations", "cons"))
                .toList();

        assertThat(ids).doesNotHaveDuplicates().contains("cons-043", "cons-082");
    }

    private static JwtRequestPostProcessor reception() {
        return token("RECEPTIONNISTE");
    }

    private static JwtRequestPostProcessor token(String role) {
        return jwt().jwt(token -> token.claim("uid", "42").claim("roles", List.of(role)));
    }

    private static String body(String patientId) {
        return """
                {"resourceType":"Encounter","status":"arrived","class":{"code":"AMB"},
                 "subject":{"reference":"Patient/%s"},
                 "period":{"start":"2026-12-04T10:00:00+01:00"},
                 "serviceProvider":{"reference":"Organization/CHU-RAB-01"}}
                """.formatted(patientId);
    }

    private static Patient patient(String id, String ins, Patient.Insurance insurance) {
        return new Patient(id, ins, null, true, "Test", "Patient", "F", null, null, null, null, null, insurance,
                List.of(), List.of(), null);
    }
}
