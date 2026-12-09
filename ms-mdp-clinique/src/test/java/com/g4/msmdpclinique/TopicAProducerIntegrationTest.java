package com.g4.msmdpclinique;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.integration.kafka.TopicAProducer;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.repository.PatientRepository;
import com.g4.msmdpclinique.service.DispensationService;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Topic A: what really lands on the topic, for every write that changes a consented patient's dossier, read
 * back with a consumer of our own from an embedded Kafka broker, against a real MongoDB.
 *
 * <p>All messages are on one partition and so in order: "nothing was published" is shown by a later write
 * that is published, and the message count that stops at the expected one.
 */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false",
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
@EmbeddedKafka(partitions = 1, topics = TopicAProducerIntegrationTest.TOPIC_A)
@AutoConfigureMockMvc
class TopicAProducerIntegrationTest extends AbstractMongoIntegrationTest {

    static final String TOPIC_A = "g4.dossier.research-consented";
    private static final String PRESCRIPTION = "/fhir/v1/mdp/MedicationRequest";
    private static final String ALLERGY = "/fhir/v1/mdp/AllergyIntolerance";
    private static final String COMPOSITION = "/fhir/v1/mdp/Composition";
    private static final String OBSERVATION = "/fhir/v1/mdp/Observation";
    private static final String DOCTOR = "INPE000000042";
    private static final String OTHER_DOCTOR = "INPE000000099";
    private static final String INS = "INS-0000000001";
    private static final String CIN = "L123456";
    private static final String PHONE = "+212600000000";
    private static final String EMAIL = "salma.alaoui@example.ma";
    private static final Instant START = Instant.parse("2026-12-05T09:00:00Z");
    private static final Duration PATIENCE = Duration.ofSeconds(30);

    @Autowired MockMvc mvc;
    @Autowired MongoOperations mongo;
    @Autowired EmbeddedKafkaBroker broker;
    @Autowired ObjectMapper json;
    @Autowired PatientRepository patients;
    @Autowired ConsultationRepository consultations;
    @Autowired AuditEventRepository audits;
    @Autowired DispensationService dispensations;
    @MockitoSpyBean TopicAProducer topicA;

    private Consumer<String, String> reader;

    @BeforeEach
    void reset() {
        patients.deleteAll();
        consultations.deleteAll();
        audits.deleteAll();
        mongo.remove(new Query(), "counters");
        patients.insert(patient(true));
        consultations.insert(consultation("cons-001", "finished", prescription("pres-108")));
        consultations.insert(consultation("cons-002", "in-progress"));
        consultations.insert(consultation("cons-003", "cancelled"));

        // Starts at the end of the topic: what earlier tests published is not ours. Assigned, not subscribed, so
        // there is no group to join and the position is fixed before the test writes anything.
        reader = new DefaultKafkaConsumerFactory<>(Map.<String, Object>of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false"),
                new StringDeserializer(), new StringDeserializer()).createConsumer();
        TopicPartition partition = new TopicPartition(TOPIC_A, 0);
        reader.assign(List.of(partition));
        reader.seekToEnd(List.of(partition));
        reader.position(partition);
    }

    @AfterEach
    void close() {
        reader.close();
    }

    // --- every write that changes the dossier --------------------------------------------------------------

    @Test
    void aNewPrescriptionPublishesTheWholeDossierKeyedByTheIns() throws Exception {
        write(PRESCRIPTION, doctor(DOCTOR), prescriptionBody("cons-002")).andExpect(status().isCreated());

        List<ConsumerRecord<String, String>> published = messages(1);
        assertThat(published.get(0).key()).isEqualTo(INS);
        JsonNode bundle = json.readTree(published.get(0).value());
        assertThat(bundle.get("resourceType").asText()).isEqualTo("Bundle");
        assertThat(bundle.get("type").asText()).isEqualTo("collection");
        assertThat(entries(bundle, "Patient")).containsExactly("pat-001");
        assertThat(entries(bundle, "Organization")).containsExactly("CHU-RAB-01");
        assertThat(entries(bundle, "Encounter")).containsExactlyInAnyOrder("cons-001", "cons-002", "cons-003");
        // The new prescription and the earlier one: the dossier, not a delta.
        assertThat(entries(bundle, "MedicationRequest")).containsExactlyInAnyOrder("pres-108", "pres-109");
        assertThat(published.get(0).value()).doesNotContain("research_consent");
        // topic-a-fhir-bundle.md: the treatment duration is in "jours".
        JsonNode prescribed = StreamSupport.stream(bundle.get("entry").spliterator(), false)
                .map(entry -> entry.get("resource"))
                .filter(resource -> "pres-109".equals(resource.path("id").asText()))
                .findFirst().orElseThrow();
        assertThat(prescribed.at("/dispenseRequest/expectedSupplyDuration/value").asDouble()).isEqualTo(30.0);
        assertThat(prescribed.at("/dispenseRequest/expectedSupplyDuration/unit").asText()).isEqualTo("jours");
    }

    @Test
    void topicAGetsTheMinimalPatientWhileEverythingKeepsTheFullOne() throws Exception {
        write(PRESCRIPTION, doctor(DOCTOR), prescriptionBody("cons-002")).andExpect(status().isCreated());

        String message = messages(1).get(0).value();
        JsonNode sent = patientOf(json.readTree(message));
        assertThat(sent.at("/identifier/0/system").asText()).isEqualTo("urn:ma:ins");
        assertThat(sent.at("/identifier/0/value").asText()).isEqualTo(INS);
        assertThat(sent.path("identifier")).hasSize(1);
        assertThat(sent.at("/name/0/family").asText()).isEqualTo("Alaoui");
        assertThat(sent.path("gender").asText()).isEqualTo("female");
        assertThat(sent.path("birthDate").asText()).isEqualTo("1990-05-14");
        assertThat(sent.has("telecom")).isFalse();
        assertThat(sent.has("address")).isFalse();
        assertThat(message).doesNotContain("urn:ma:cin", CIN, PHONE, EMAIL, "Orangers");

        // $everything is unchanged: the same patient, in full.
        String everything = mvc.perform(get("/fhir/v1/mdp/Patient/pat-001/$everything").with(doctor(DOCTOR)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode full = patientOf(json.readTree(everything));
        assertThat(full.path("identifier")).hasSize(2);
        assertThat(full.at("/identifier/1/system").asText()).isEqualTo("urn:ma:cin");
        assertThat(full.at("/identifier/1/value").asText()).isEqualTo(CIN);
        assertThat(full.at("/telecom/0/value").asText()).isEqualTo(PHONE);
        assertThat(full.at("/telecom/1/value").asText()).isEqualTo(EMAIL);
        assertThat(full.at("/address/0/line/0").asText()).isEqualTo("12 rue des Orangers");
        assertThat(full.at("/address/0/city").asText()).isEqualTo("Rabat");
    }

    @Test
    void aDispensationPublishesTheDossierWithIt() throws Exception {
        dispensations.record(dispensation("g2-0001", "pres-108"));

        JsonNode bundle = json.readTree(messages(1).get(0).value());
        assertThat(entries(bundle, "MedicationDispense")).containsExactly("disp-pres108-01");
        JsonNode dispensed = StreamSupport.stream(bundle.get("entry").spliterator(), false)
                .map(entry -> entry.get("resource"))
                .filter(resource -> "disp-pres108-01".equals(resource.path("id").asText()))
                .findFirst().orElseThrow();
        assertThat(dispensed.at("/identifier/0/value").asText()).isEqualTo("g2-0001");
        assertThat(dispensed.at("/medicationCodeableConcept/text").asText()).isEqualTo("Amlodipine 5 mg");
        assertThat(dispensed.at("/medicationCodeableConcept/coding/0/code").asText()).isEqualTo("C08CA01");
    }

    @Test
    void anAllergyAnObservationAndAReportEachPublish() throws Exception {
        write(ALLERGY, doctor(DOCTOR), allergyBody()).andExpect(status().isCreated());
        write(OBSERVATION, doctor(DOCTOR), observationBody("cons-002")).andExpect(status().isCreated());
        write(COMPOSITION, doctor(DOCTOR), reportBody("cons-002")).andExpect(status().isCreated());

        List<ConsumerRecord<String, String>> published = messages(3);
        assertThat(entries(json.readTree(published.get(0).value()), "AllergyIntolerance"))
                .contains("all-pat001-01", "all-pat001-02");
        assertThat(entries(json.readTree(published.get(1).value()), "Observation")).containsExactly("obs-cons002-01");
        assertThat(entries(json.readTree(published.get(2).value()), "Composition")).containsExactly("comp-cons002");
        assertThat(published).extracting(ConsumerRecord::key).containsOnly(INS);
    }

    // --- who is not published -------------------------------------------------------------------------------

    @Test
    void withoutConsentNothingIsPublishedAndTheWriteStillSucceeds() throws Exception {
        patients.save(patient(false));
        write(PRESCRIPTION, doctor(DOCTOR), prescriptionBody("cons-002")).andExpect(status().isCreated());

        // The consent comes back: only what is written from then on goes out.
        patients.save(patient(true));
        write(PRESCRIPTION, doctor(DOCTOR), prescriptionBody("cons-002")).andExpect(status().isCreated());

        List<ConsumerRecord<String, String>> published = messages(1);
        assertThat(entries(json.readTree(published.get(0).value()), "MedicationRequest"))
                .containsExactlyInAnyOrder("pres-108", "pres-109", "pres-110");
        assertThat(messagesWithin(Duration.ofSeconds(3))).isEmpty();
    }

    @Test
    void aRefusedWritePublishesNothing() throws Exception {
        write(PRESCRIPTION, doctor(OTHER_DOCTOR), prescriptionBody("cons-002")).andExpect(status().isForbidden());
        write(PRESCRIPTION, doctor(DOCTOR), prescriptionBody("cons-003")).andExpect(status().isConflict());
        write(ALLERGY, doctor("INPE000000007"), allergyBody()).andExpect(status().isForbidden());
        write(PRESCRIPTION, doctor(DOCTOR), prescriptionBody("cons-002")).andExpect(status().isCreated());

        // Only the one that was stored: the refusals came first, so they would be ahead of it.
        assertThat(entries(json.readTree(messages(1).get(0).value()), "MedicationRequest"))
                .containsExactlyInAnyOrder("pres-108", "pres-109");
        assertThat(messagesWithin(Duration.ofSeconds(3))).isEmpty();
    }

    // --- the write comes first ------------------------------------------------------------------------------

    @Test
    void aBrokerFailureNeverFailsTheWrite() throws Exception {
        doThrow(new IllegalStateException("broker is away")).when(topicA).send(any(), any());

        write(PRESCRIPTION, doctor(DOCTOR), prescriptionBody("cons-002")).andExpect(status().isCreated());
        dispensations.record(dispensation("g2-0001", "pres-108"));

        assertThat(consultations.findById("cons-002").orElseThrow().prescriptions()).hasSize(1);
        assertThat(consultations.findById("cons-001").orElseThrow().prescriptions().get(0).dispensations()).hasSize(1);
        assertThat(audits.count()).isEqualTo(2);
        assertThat(messagesWithin(Duration.ofSeconds(3))).isEmpty();
    }

    // --- helpers -------------------------------------------------------------------------------------------

    private ResultActions write(String url, JwtRequestPostProcessor caller, String body) throws Exception {
        return mvc.perform(post(url).with(caller).contentType("application/fhir+json").content(body));
    }

    /** Waits for {@code expected} messages. */
    private List<ConsumerRecord<String, String>> messages(int expected) {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        long deadline = System.nanoTime() + PATIENCE.toNanos();
        while (found.size() < expected && System.nanoTime() < deadline) {
            reader.poll(Duration.ofMillis(500)).forEach(found::add);
        }
        assertThat(found).as("messages on " + TOPIC_A).hasSize(expected);
        return found;
    }

    /** Whatever arrives within the given time. */
    private List<ConsumerRecord<String, String>> messagesWithin(Duration wait) {
        List<ConsumerRecord<String, String>> found = new ArrayList<>();
        long deadline = System.nanoTime() + wait.toNanos();
        while (System.nanoTime() < deadline) {
            reader.poll(Duration.ofMillis(500)).forEach(found::add);
        }
        return found;
    }

    /** The Patient resource of a Bundle. */
    private static JsonNode patientOf(JsonNode bundle) {
        return StreamSupport.stream(bundle.get("entry").spliterator(), false)
                .map(entry -> entry.get("resource"))
                .filter(resource -> "Patient".equals(resource.get("resourceType").asText()))
                .findFirst().orElseThrow();
    }

    /** The ids of the Bundle entries of one resource type. */
    private static List<String> entries(JsonNode bundle, String resourceType) {
        return StreamSupport.stream(bundle.get("entry").spliterator(), false)
                .map(entry -> entry.get("resource"))
                .filter(resource -> resourceType.equals(resource.get("resourceType").asText()))
                .map(resource -> resource.get("id").asText())
                .toList();
    }

    private static JwtRequestPostProcessor doctor(String inpe) {
        return jwt().jwt(token -> token.claim("uid", "9").claim("roles", List.of("MEDECIN")).claim("inpe", inpe));
    }

    private static Patient patient(boolean consent) {
        return new Patient("pat-001", INS, CIN, true, "Alaoui", "Salma", "female", LocalDate.of(1990, 5, 14),
                "12 rue des Orangers", "Rabat", PHONE, EMAIL, null,
                List.of(new Patient.Allergy("all-pat001-01", "Pénicilline", "allergy", "high", "active", null, null,
                        null)),
                List.of(), new Patient.ResearchConsent(consent, START, "pat-001"));
    }

    private static Consultation.Prescription prescription(String id) {
        return new Consultation.Prescription(id, "Amlodipine 5 mg", "C08CA01", "1/jour", 30.0, "comprimé", 30, null,
                LocalDate.of(2026, 11, 20), null, "active", List.of());
    }

    private static Consultation consultation(String id, String status, Consultation.Prescription... prescriptions) {
        return new Consultation(id, "pat-001", status, "AMB", null, "Contrôle", START, null,
                new Consultation.Doctor(DOCTOR, "Benali", "Nadia", null),
                new Consultation.Organization("CHU-RAB-01", "CHU", "hospital"),
                List.of(), List.of(), List.of(), List.of(prescriptions), null, List.of());
    }

    private static String prescriptionBody(String consultationId) {
        return """
                {"resourceType":"MedicationRequest","status":"active","intent":"order",
                 "medicationCodeableConcept":{"text":"Amlodipine 5 mg, comprimé",
                   "coding":[{"system":"http://www.whocc.no/atc","code":"C08CA01"}]},
                 "subject":{"reference":"Patient/pat-001"},"encounter":{"reference":"Encounter/%s"},
                 "dosageInstruction":[{"text":"1 comprimé par jour"}],
                 "dispenseRequest":{"validityPeriod":{"start":"2026-12-05","end":"2027-03-05"},
                   "numberOfRepeatsAllowed":2,"quantity":{"value":30,"unit":"comprimé"},
                   "expectedSupplyDuration":{"value":30,"unit":"d"}}}
                """.formatted(consultationId);
    }

    private static String allergyBody() {
        return """
                {"resourceType":"AllergyIntolerance","clinicalStatus":{"coding":[{"code":"active"}]},
                 "type":"allergy","criticality":"high","code":{"text":"Aspirine"},
                 "patient":{"reference":"Patient/pat-001"},"recordedDate":"2026-12-05",
                 "reaction":[{"manifestation":[{"text":"Urticaire"}],"severity":"moderate"}]}
                """;
    }

    private static String observationBody(String consultationId) {
        return """
                {"resourceType":"Observation","status":"final",
                 "category":[{"coding":[{"code":"vital-signs"}]}],
                 "code":{"coding":[{"code":"8867-4","display":"Heart rate"}]},
                 "subject":{"reference":"Patient/pat-001"},
                 "encounter":{"reference":"Encounter/%s"},
                 "effectiveDateTime":"2026-12-05T10:05:00+01:00",
                 "valueQuantity":{"value":72,"unit":"/min"}}
                """.formatted(consultationId);
    }

    private static String reportBody(String consultationId) {
        return """
                {"resourceType":"Composition","status":"final",
                 "type":{"coding":[{"system":"http://loinc.org","code":"11488-4"}]},
                 "subject":{"reference":"Patient/pat-001"},"encounter":{"reference":"Encounter/%s"},
                 "author":[{"reference":"Practitioner/INPE000000042","display":"Nadia Benali"}],
                 "title":"Compte rendu de consultation",
                 "section":[{"title":"Conclusion","text":{"status":"generated","div":"Tension contrôlée"}}]}
                """.formatted(consultationId);
    }

    private static String dispensation(String identifier, String prescriptionId) {
        return """
                {"resourceType":"MedicationDispense",
                 "identifier":[{"value":"%s"}],
                 "authorizingPrescription":[{"reference":"MedicationRequest/%s"}],
                 "performer":[{"actor":{"reference":"Practitioner/INPE000000321"},
                               "onBehalfOf":{"reference":"Organization/PHARM-RAB-012"}}],
                 "whenHandedOver":"2026-12-06T10:30:00+01:00",
                 "quantity":{"value":30},
                 "medicationCodeableConcept":{"coding":[{"code":"C08CA01"}],"text":"Amlodipine 5 mg"},
                 "daysSupply":{"value":30}}
                """.formatted(identifier, prescriptionId);
    }
}
