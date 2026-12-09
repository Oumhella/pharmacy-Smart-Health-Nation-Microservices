package com.g4.msmdpclinique;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.integration.kafka.TopicAProducer;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.repository.PatientRepository;
import com.g4.msmdpclinique.service.TopicBIngestionService;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.data.mongodb.core.query.Criteria.where;

/**
 * The Topic B consumer, from a message on an embedded Kafka broker to the stored dossier, its audit event, the
 * dead-letter topic and the Topic A publication, against a real MongoDB.
 *
 * <p>All messages are on one partition and so handled in order: "nothing was written" is shown by a later message
 * that is.
 */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false",
        "spring.kafka.listener.auto-startup=true",
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}"
})
@EmbeddedKafka(partitions = 1, topics = {
        TopicBConsumerIntegrationTest.TOPIC, TopicBConsumerIntegrationTest.DEAD_LETTERS,
        TopicBConsumerIntegrationTest.TOPIC_A, "g2.dispensation.completed"})
class TopicBConsumerIntegrationTest extends AbstractMongoIntegrationTest {

    static final String TOPIC = "g5.dossier.updated";
    static final String DEAD_LETTERS = "g5.dossier.updated.dlq";
    static final String TOPIC_A = "g4.dossier.research-consented";
    private static final String SOURCE = "groupe-e.ms-medical-scribe";
    private static final Instant START = Instant.parse("2026-12-05T09:00:00Z");
    private static final Duration PATIENCE = Duration.ofSeconds(30);

    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired EmbeddedKafkaBroker broker;
    @Autowired MongoOperations mongo;
    @Autowired ObjectMapper json;
    @Autowired ConsultationRepository consultations;
    @Autowired PatientRepository patients;
    @Autowired AuditEventRepository audits;
    @MockitoSpyBean TopicBIngestionService service;
    @MockitoSpyBean TopicAProducer topicA;

    @BeforeEach
    void reset() {
        consultations.deleteAll();
        patients.deleteAll();
        audits.deleteAll();
        mongo.remove(new Query(), "counters");
        mongo.remove(new Query(), "topic_b_offsets");
    }

    // --- a new dossier -------------------------------------------------------------------------------------

    @Test
    void aNewDossierIsStoredAndAudited() {
        send("INS-001", dossier(m -> { }));

        awaitAudits(1);
        Patient patient = patients.findById("pat-001").orElseThrow();
        assertThat(patient.ins()).isEqualTo("INS-001");
        assertThat(patient.phoneNumber()).isEqualTo("+212600000000");
        assertThat(patient.birthDate()).isEqualTo(LocalDate.of(1990, 5, 14));
        assertThat(patient.allergies()).extracting(Patient.Allergy::substance).containsExactly("Pénicilline");
        assertThat(patient.conditions()).extracting(Patient.PatientCondition::code).containsExactly("I10");
        assertThat(patient.insurance()).isNull();
        // G5 claims consent in its copy: only the patient grants it, so a new patient starts without.
        assertThat(patient.researchConsent().granted()).isFalse();

        Consultation stored = consultations.findById("cons-001").orElseThrow();
        assertThat(stored.patientId()).isEqualTo("pat-001");
        assertThat(stored.status()).isEqualTo("finished");
        assertThat(stored.encounterClass()).isEqualTo("AMB");
        assertThat(stored.startDate()).isEqualTo(Instant.parse("2026-12-05T08:00:00Z"));
        assertThat(stored.doctor().inpe()).isEqualTo("INPE000000042");
        assertThat(stored.observations()).extracting(Consultation.Observation::code).containsExactly("8867-4");
        assertThat(stored.compteRendu().sections()).hasSize(1);
        // G5 does not write dispensations (Topic C does): the one it sent is dropped.
        assertThat(stored.prescriptions()).singleElement().satisfies(prescription -> {
            assertThat(prescription.atcCode()).isEqualTo("C08CA01");
            assertThat(prescription.dispensations()).isNullOrEmpty();
        });

        // Stored the way the read side expects it: the reference's names, and no type hint.
        Document raw = mongo.findById("cons-001", Document.class, "consultations");
        assertThat(raw).containsKeys("patient_id", "class", "compte_rendu", "attached_documents");
        assertThat(raw.getList("prescriptions", Document.class).get(0)).containsKey("atc_code")
                .doesNotContainKeys("_class", "dispensations");
        assertThat(raw.get("compte_rendu", Document.class)).doesNotContainKey("_class");

        assertThat(appliedVersion("cons-001")).isEqualTo(2L);
        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.action()).isEqualTo("C");
            assertThat(event.outcome()).isEqualTo("0");
            assertThat(event.scope()).isEqualTo("dossier.sync");
            assertThat(event.reason()).isEqualTo("dossier_ingested");
            assertThat(event.agent()).isEqualTo(new AuditEvent.Agent("system", SOURCE, null, null, null, null));
            assertThat(event.entity()).isEqualTo(new AuditEvent.EntityRef("Patient", "pat-001", "pat-001"));
        });
    }

    // --- an existing dossier -------------------------------------------------------------------------------

    @Test
    void anUpdateTakesG5sFieldsButKeepsWhatS4Owns() {
        Consultation.Dispensation dispensed = dispensation("disp-pres108-01", "g2-0001");
        patients.insert(patient("pat-001", "INS-001", true));
        consultations.insert(consultation("cons-001", "pat-001", prescription("pres-108", List.of(dispensed))));
        mongo.updateFirst(Query.query(where("_id").is("cons-001")),
                new Update().set("compte_rendu_history", List.of(new Document("title", "version 1"))),
                "consultations");

        send("INS-001", dossier(m -> { }));

        awaitAudits(1);
        Patient patient = patients.findById("pat-001").orElseThrow();
        assertThat(patient.nom()).isEqualTo("Alaoui");
        assertThat(patient.allergies()).hasSize(1);
        // Insurance is S4's, and consent is the patient's: G5's copy changes neither.
        assertThat(patient.insurance()).isEqualTo(patient("pat-001", "INS-001", true).insurance());
        assertThat(patient.researchConsent()).isEqualTo(new Patient.ResearchConsent(true, START, "patient"));

        Consultation stored = consultations.findById("cons-001").orElseThrow();
        assertThat(stored.status()).isEqualTo("finished");
        assertThat(stored.prescriptions()).singleElement().satisfies(prescription -> {
            assertThat(prescription.posologie()).isEqualTo("1 comprimé par jour le matin");
            assertThat(prescription.dispensations()).containsExactly(dispensed);
        });
        // What the entity does not map is not lost with the update.
        assertThat(mongo.findById("cons-001", Document.class, "consultations").getList("compte_rendu_history",
                Document.class)).hasSize(1);

        assertThat(appliedVersion("cons-001")).isEqualTo(2L);
        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.action()).isEqualTo("U");
            assertThat(event.outcome()).isEqualTo("0");
        });
        // The patient consented, so the dossier goes out on Topic A, keyed by the INS.
        verify(topicA, timeout(PATIENCE.toMillis())).send(eq("INS-001"), anyString());
    }

    @Test
    void aPrescriptionG5LeavesOutIsDroppedUnlessItHoldsADispensation() {
        patients.insert(patient("pat-001", "INS-001", false));
        consultations.insert(consultation("cons-001", "pat-001",
                prescription("pres-107", List.of()),
                prescription("pres-108", List.of(dispensation("disp-pres108-01", "g2-0001"))),
                prescription("pres-109", List.of(dispensation("disp-pres109-01", "g2-0002")))));

        send("INS-001", dossier(m -> { }));

        awaitAudits(1);
        assertThat(consultations.findById("cons-001").orElseThrow().prescriptions())
                .extracting(Consultation.Prescription::id).containsExactlyInAnyOrder("pres-108", "pres-109");
    }

    // --- idempotence ---------------------------------------------------------------------------------------

    @Test
    void aVersionAlreadyAppliedIsIgnoredWhateverItSays() {
        send("INS-001", dossier(version(3, "Récent")));
        send("INS-001", dossier(version(3, "Rejoué")));
        send("INS-001", dossier(version(2, "Ancien")));
        // The marker: another consultation, so it is applied, and it comes after the three above.
        send("INS-001", dossier(m -> {
            ObjectNode update = update(m);
            update.put("version", 1);
            ((ObjectNode) update.get("consultation")).put("id", "cons-002");
        }));

        awaitAudits(2);
        assertThat(consultations.findById("cons-001").orElseThrow().motif()).isEqualTo("Récent");
        assertThat(appliedVersion("cons-001")).isEqualTo(3L);
        assertThat(appliedVersion("cons-002")).isEqualTo(1L);
        assertThat(audits.count()).isEqualTo(2);
    }

    @Test
    void aVersionAboveTheAppliedOneReplacesTheConsultation() {
        send("INS-001", dossier(version(1, "Premier")));
        send("INS-001", dossier(version(2, "Second")));

        awaitAudits(2);
        assertThat(consultations.findById("cons-001").orElseThrow().motif()).isEqualTo("Second");
        assertThat(appliedVersion("cons-001")).isEqualTo(2L);
    }

    // --- Topic A -------------------------------------------------------------------------------------------

    @Test
    void aPatientWhoDidNotConsentIsNotPublished() {
        patients.insert(patient("pat-001", "INS-001", false));

        send("INS-001", dossier(m -> { }));

        awaitAudits(1);
        verify(topicA, after(1_000).never()).send(any(), any());
    }

    @Test
    void aReplayPublishesNothing() {
        patients.insert(patient("pat-001", "INS-001", true));
        send("INS-001", dossier(m -> { }));
        verify(topicA, timeout(PATIENCE.toMillis())).send(eq("INS-001"), anyString());

        send("INS-001", dossier(m -> { }));
        // The marker, so the replay above has been dealt with.
        send("INS-001", dossier(version(5, "Marqueur")));

        awaitAudits(2);
        verify(topicA, timeout(PATIENCE.toMillis()).times(2)).send(eq("INS-001"), anyString());
        verify(topicA, after(500).times(2)).send(any(), any());
    }

    // --- rejection -----------------------------------------------------------------------------------------

    @Test
    void anUnusableMessageGoesToTheDeadLetterTopicAndIsAudited() {
        String payload = dossier(m -> ((ObjectNode) m.get("patient")).remove("ins"));
        send("incomplete", payload);

        assertThat(deadLetter("incomplete").value()).isEqualTo(payload);
        awaitAudits(1);
        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.action()).isEqualTo("U");
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.scope()).isEqualTo("dossier.sync");
            assertThat(event.reason()).isEqualTo("invalid_event");
            assertThat(event.agent()).isEqualTo(new AuditEvent.Agent("system", SOURCE, null, null, null, null));
            assertThat(event.entity()).isEqualTo(new AuditEvent.EntityRef("Patient", null, null));
        });
        assertThat(patients.count()).isZero();
        assertThat(consultations.count()).isZero();
    }

    @Test
    void anUnreadableMessageIsAuditedWithoutASource() {
        send("garbage", "{");

        deadLetter("garbage");
        awaitAudits(1);
        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.reason()).isEqualTo("invalid_event");
            assertThat(event.agent().identity()).isEqualTo("groupe-e.unknown");
        });
    }

    @Test
    void aConsultationOfAnotherPatientRefusesTheWholeMessageBeforeAnyWrite() {
        patients.insert(patient("pat-002", "INS-002", false));
        consultations.insert(consultation("cons-001", "pat-002"));
        String payload = dossier(m -> { });
        send("stolen", payload);

        assertThat(deadLetter("stolen").value()).isEqualTo(payload);
        awaitAudits(1);
        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.entity()).isEqualTo(new AuditEvent.EntityRef("Patient", null, "pat-001"));
        });
        assertThat(patients.findById("pat-001")).isEmpty();
        assertThat(consultations.findById("cons-001").orElseThrow().patientId()).isEqualTo("pat-002");
    }

    @Test
    void anInsOfAnotherDossierRefusesTheMessage() {
        patients.insert(patient("pat-002", "INS-001", false));
        send("twin", dossier(m -> { }));

        deadLetter("twin");
        awaitAudits(1);
        assertThat(audits.findAll()).singleElement().satisfies(event -> assertThat(event.outcome()).isEqualTo("4"));
        assertThat(patients.findById("pat-001")).isEmpty();
        assertThat(consultations.count()).isZero();
    }

    @Test
    void aRejectedMessageDoesNotBlockTheNextOne() {
        send("k1", "{");
        send("k2", dossier(m -> { }));

        awaitAudits(2);
        assertThat(patients.findById("pat-001")).isPresent();
    }

    // --- transient failure ---------------------------------------------------------------------------------

    @Test
    void aTransientFailureIsRetriedNotDeadLettered() {
        doThrow(new IllegalStateException("MongoDB is away")).doCallRealMethod().when(service).ingest(any());

        send("flaky", dossier(m -> { }));

        awaitAudits(1);
        assertThat(patients.findById("pat-001")).isPresent();
        assertThat(audits.findAll()).singleElement().satisfies(event -> assertThat(event.outcome()).isEqualTo("0"));
        assertThat(deadLettersWithKey("flaky")).isEmpty();
    }

    // --- helpers -------------------------------------------------------------------------------------------

    private void send(String key, String payload) {
        kafka.send(TOPIC, key, payload).join();
    }

    private void awaitAudits(int expected) {
        await().atMost(PATIENCE).untilAsserted(() -> assertThat(audits.count()).isEqualTo(expected));
    }

    private Long appliedVersion(String consultationId) {
        Document stored = mongo.findById(consultationId, Document.class, "topic_b_offsets");
        return stored == null ? null : stored.get("version", Number.class).longValue();
    }

    /** The committed fixture, changed by {@code change}. */
    private String dossier(Consumer<ObjectNode> change) {
        try (InputStream fixture = new ClassPathResource("topic-b/dossier-update.json").getInputStream()) {
            ObjectNode message = (ObjectNode) json.readTree(fixture);
            change.accept(message);
            return json.writeValueAsString(message);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ObjectNode update(ObjectNode message) {
        return (ObjectNode) message.get("consultations").get(0);
    }

    private static Consumer<ObjectNode> version(int version, String motif) {
        return message -> {
            update(message).put("version", version);
            ((ObjectNode) update(message).get("consultation")).put("motif", motif);
        };
    }

    private ConsumerRecord<String, String> deadLetter(String key) {
        long deadline = System.nanoTime() + PATIENCE.toNanos();
        while (System.nanoTime() < deadline) {
            List<ConsumerRecord<String, String>> found = deadLettersWithKey(key);
            if (!found.isEmpty()) {
                return found.get(0);
            }
        }
        throw new AssertionError("nothing on " + DEAD_LETTERS + " for key " + key);
    }

    /** Reads the whole dead-letter topic once, from the start, with a consumer of its own. */
    private List<ConsumerRecord<String, String>> deadLettersWithKey(String key) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString(),
                ConsumerConfig.GROUP_ID_CONFIG, "dlq-reader-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        List<ConsumerRecord<String, String>> matching = new ArrayList<>();
        try (org.apache.kafka.clients.consumer.Consumer<String, String> reader = new DefaultKafkaConsumerFactory<>(
                config, new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            reader.subscribe(List.of(DEAD_LETTERS));
            for (int polls = 0; polls < 6; polls++) {
                reader.poll(Duration.ofMillis(500)).forEach(record -> {
                    if (key.equals(record.key())) {
                        matching.add(record);
                    }
                });
                if (!matching.isEmpty()) {
                    break;
                }
            }
        }
        return matching;
    }

    private static Patient patient(String id, String ins, boolean consent) {
        return new Patient(id, ins, null, true, "Ancien", "Salma", "F", LocalDate.of(1990, 1, 1),
                null, null, null, null,
                new Patient.Insurance("CNSS", "CNSS-987654321", "actif", LocalDate.of(2015, 3, 1), null,
                        new Patient.Ald(true, "Hypertension artérielle", LocalDate.of(2024, 3, 1))),
                List.of(), List.of(), new Patient.ResearchConsent(consent, START, "patient"));
    }

    private static Consultation.Prescription prescription(String id, List<Consultation.Dispensation> dispensations) {
        return new Consultation.Prescription(id, "Amlodipine 5 mg", "C08CA01", "ancienne posologie", 30.0,
                "comprimé", 30, null, LocalDate.of(2026, 12, 5), null, "active", dispensations);
    }

    private static Consultation.Dispensation dispensation(String id, String identifier) {
        return new Consultation.Dispensation(id, identifier,
                new Consultation.Pharmacien("INPE000000321", null), new Consultation.Pharmacie("PHARM-RAB-012", null),
                START, 30.0, "Amlodipine 5 mg", "C08CA01", 30, "completed");
    }

    private static Consultation consultation(String id, String patientId, Consultation.Prescription... prescriptions) {
        return new Consultation(id, patientId, "in-progress", "AMB", null, "Contrôle", START, null,
                new Consultation.Doctor("INPE000000042", "Benali", "Nadia", null),
                new Consultation.Organization("CHU-RAB-01", "CHU", "hospital"),
                List.of(), List.of(), List.of(), List.of(prescriptions), null, List.of());
    }
}
