package com.g4.msmdpclinique.integration.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TopicBMessageReaderTest {

    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();

    /** A plain mapper, which refuses unknown properties unless the reader says otherwise. */
    private final TopicBMessageReader reader = new TopicBMessageReader(JSON);

    /** The committed fixture, changed by {@code change}. */
    static String mutated(Consumer<ObjectNode> change) {
        try (var fixture = new ClassPathResource("topic-b/dossier-update.json").getInputStream()) {
            ObjectNode message = (ObjectNode) JSON.readTree(fixture);
            change.accept(message);
            return JSON.writeValueAsString(message);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void theDossierIsReadAndWhatWeDoNotStoreIsIgnored() {
        TopicBMessage message = reader.read(mutated(m -> { }));

        assertThat(message.source()).isEqualTo("ms-medical-scribe");
        assertThat(message.patient().id()).isEqualTo("pat-001");
        assertThat(message.patient().birthDate()).isEqualTo(LocalDate.of(1990, 5, 14));
        assertThat(message.patient().phoneNumber()).isEqualTo("+212600000000");
        assertThat(message.patient().allergies()).hasSize(1);
        assertThat(message.consultations()).singleElement().satisfies(update -> {
            assertThat(update.version()).isEqualTo(2L);
            assertThat(update.consultation().id()).isEqualTo("cons-001");
            assertThat(update.consultation().encounterClass()).isEqualTo("AMB");
            assertThat(update.consultation().startDate()).isEqualTo(Instant.parse("2026-12-05T08:00:00Z"));
            assertThat(update.consultation().prescriptions()).singleElement()
                    .satisfies(prescription -> assertThat(prescription.atcCode()).isEqualTo("C08CA01"));
            assertThat(update.consultation().compteRendu().sections()).hasSize(1);
        });
    }

    @Test
    void aPatientAloneIsAValidMessage() {
        assertThat(reader.read(mutated(m -> m.remove("consultations"))).consultations()).isNull();
        assertThat(reader.read(mutated(m -> m.putArray("consultations"))).consultations()).isEmpty();
    }

    @Test
    void theSourceOfARefusedMessageIsKeptWhenItIsReadable() {
        assertThatThrownBy(() -> reader.read(mutated(m -> patient(m).remove("ins"))))
                .isInstanceOfSatisfying(TopicBRejected.class, rejected -> {
                    assertThat(rejected.source()).isEqualTo("ms-medical-scribe");
                    assertThat(rejected.reason()).isEqualTo("invalid_event");
                });
        // A source that could end up in the audit trail as anything is not trusted.
        assertThatThrownBy(() -> reader.read(mutated(m -> {
            m.put("source", "not a/valid source");
            patient(m).remove("ins");
        }))).isInstanceOfSatisfying(TopicBRejected.class, rejected -> assertThat(rejected.source()).isNull());
    }

    @Test
    void anUnreadableMessageIsRejectedWithoutASource() {
        for (String payload : new String[] {null, "", "  ", "{", "[]", "{\"patient\":\"x\"}"}) {
            assertThatThrownBy(() -> reader.read(payload)).as("payload %s", payload)
                    .isInstanceOfSatisfying(TopicBRejected.class, rejected -> assertThat(rejected.source()).isNull());
        }
    }

    static Stream<Arguments> unusableMessages() {
        return Stream.of(
                Arguments.of("no patient", (Consumer<ObjectNode>) m -> m.remove("patient")),
                Arguments.of("no patient id", (Consumer<ObjectNode>) m -> patient(m).remove("id")),
                Arguments.of("blank INS", (Consumer<ObjectNode>) m -> patient(m).put("ins", " ")),
                Arguments.of("no name", (Consumer<ObjectNode>) m -> patient(m).remove("nom")),
                Arguments.of("no gender", (Consumer<ObjectNode>) m -> patient(m).remove("gender")),
                Arguments.of("no birth date", (Consumer<ObjectNode>) m -> patient(m).remove("birthDate")),
                Arguments.of("an empty consultation", (Consumer<ObjectNode>) m -> update(m).putNull("consultation")),
                Arguments.of("no consultation id", (Consumer<ObjectNode>) m -> consultation(m).remove("id")),
                Arguments.of("no version", (Consumer<ObjectNode>) m -> update(m).remove("version")),
                Arguments.of("a negative version", (Consumer<ObjectNode>) m -> update(m).put("version", -1)),
                Arguments.of("another patient's consultation",
                        (Consumer<ObjectNode>) m -> consultation(m).put("patient_id", "pat-002")),
                Arguments.of("no status", (Consumer<ObjectNode>) m -> consultation(m).remove("status")),
                Arguments.of("no class", (Consumer<ObjectNode>) m -> consultation(m).remove("class")),
                Arguments.of("no start date", (Consumer<ObjectNode>) m -> consultation(m).remove("startDate")),
                Arguments.of("a bad date", (Consumer<ObjectNode>) m -> consultation(m).put("startDate", "yesterday")),
                Arguments.of("the same consultation twice",
                        (Consumer<ObjectNode>) m -> ((ArrayNode) m.get("consultations")).add(update(m).deepCopy())));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unusableMessages")
    void anUnusableMessageIsRejected(String description, Consumer<ObjectNode> change) {
        String payload = mutated(change);

        assertThatThrownBy(() -> reader.read(payload)).isInstanceOf(TopicBRejected.class);
    }

    private static ObjectNode patient(ObjectNode message) {
        return (ObjectNode) message.get("patient");
    }

    private static ObjectNode update(ObjectNode message) {
        return (ObjectNode) message.get("consultations").get(0);
    }

    private static ObjectNode consultation(ObjectNode message) {
        return (ObjectNode) update(message).get("consultation");
    }

    @Test
    void theMapperUnderTestIsNotTheLenientOne() throws JsonProcessingException {
        // Guards the premise of the tests above: only the reader's own copy ignores unknown properties.
        assertThatThrownBy(() -> JSON.readValue(mutated(m -> { }), TopicBMessage.class))
                .isInstanceOf(JsonProcessingException.class);
    }
}
