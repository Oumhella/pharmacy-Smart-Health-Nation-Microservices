package com.g4.msmdpclinique.fhir.mapper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.g4.msmdpclinique.integration.kafka.DispensationRejected;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Instant;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DispensationEventMapperTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** A plain mapper, which refuses unknown properties unless the mapper under test says otherwise. */
    private final DispensationEventMapper mapper = new DispensationEventMapper(JSON);

    static final String VALID = """
            {"resourceType":"MedicationDispense","status":"completed",
             "identifier":[{"system":"urn:g2:dispensation","value":"40a97a7a-482b-4d83-89a4-2bb2cd69305c-1"}],
             "subject":{"reference":"Patient/pat-001","display":"Salma Alaoui"},
             "authorizingPrescription":[{"reference":"MedicationRequest/pres-108"}],
             "performer":[{"actor":{"reference":"Practitioner/INPE000000321"},
                           "onBehalfOf":{"reference":"Organization/PHARM-RAB-012"}}],
             "whenHandedOver":"2026-12-06T10:30:00+01:00",
             "quantity":{"value":30,"unit":"comprimé","system":"http://unitsofmeasure.org","code":"1"},
             "medicationCodeableConcept":{"coding":[{"system":"http://www.whocc.no/atc","code":"C08CA01",
                                                     "display":"Amlodipine"}],"text":"Amlodipine 5 mg"},
             "daysSupply":{"value":30,"unit":"jours"}}
            """;

    /** The valid message, changed by {@code change}. */
    static String mutated(Consumer<ObjectNode> change) {
        try {
            ObjectNode message = (ObjectNode) JSON.readTree(VALID);
            change.accept(message);
            return JSON.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The object at a JSON pointer such as {@code /performer/0}. */
    private static ObjectNode at(ObjectNode message, String pointer) {
        JsonNode node = message.at(pointer);
        if (!(node instanceof ObjectNode object)) {
            throw new IllegalStateException(pointer + " is not an object in the fixture");
        }
        return object;
    }

    @Test
    void theNineValuesAreRead() {
        DispensationEventMapper.Parsed parsed = mapper.parse(VALID);

        assertThat(parsed).isEqualTo(new DispensationEventMapper.Parsed(
                "40a97a7a-482b-4d83-89a4-2bb2cd69305c-1", "pres-108", "INPE000000321", "PHARM-RAB-012",
                Instant.parse("2026-12-06T09:30:00Z"), 30.0, "Amlodipine 5 mg", "C08CA01", 30));
    }

    @Test
    void everythingElseIsIgnoredAndOnlyTheFirstEntryOfAListIsRead() {
        String message = mutated(m -> {
            m.put("status", "whatever");
            m.putObject("extra").put("a", 1);
            m.put("whenHandedOver", "2026-12-06T09:30:00Z");
            ArrayNode prescriptions = m.putArray("authorizingPrescription");
            prescriptions.addObject().put("reference", "MedicationRequest/pres-108");
            prescriptions.addObject().put("reference", "MedicationRequest/pres-1");
        });

        DispensationEventMapper.Parsed parsed = mapper.parse(message);

        assertThat(parsed.prescriptionId()).isEqualTo("pres-108");
        assertThat(parsed.whenHandedOver()).isEqualTo(Instant.parse("2026-12-06T09:30:00Z"));
    }

    @Test
    void theInpeIsKeptAsSentWhateverItsFormat() {
        String message = mutated(m -> at(m, "/performer/0/actor").put("reference", "Practitioner/12345"));

        assertThat(mapper.parse(message).pharmacienInpe()).isEqualTo("12345");
    }

    static Stream<Arguments> unusableMessages() {
        return Stream.of(
                Arguments.of("truncated JSON", "{"),
                Arguments.of("not JSON", "not json"),
                Arguments.of("a JSON array", "[]"),
                Arguments.of("a JSON string", "\"text\""),
                Arguments.of("JSON null", "null"),
                Arguments.of("an empty object", "{}"),
                Arguments.of("another resource", mutated(m -> m.put("resourceType", "Observation"))),
                Arguments.of("no resourceType", mutated(m -> m.remove("resourceType"))),

                Arguments.of("no identifier", mutated(m -> m.remove("identifier"))),
                Arguments.of("empty identifier list", mutated(m -> m.putArray("identifier"))),
                Arguments.of("blank identifier value",
                        mutated(m -> at(m, "/identifier/0").put("value", "  "))),

                Arguments.of("no prescription", mutated(m -> m.remove("authorizingPrescription"))),
                Arguments.of("prescription without its type",
                        mutated(m -> at(m, "/authorizingPrescription/0").put("reference", "pres-108"))),
                Arguments.of("prescription of another type",
                        mutated(m -> at(m, "/authorizingPrescription/0").put("reference", "Observation/pres-108"))),

                Arguments.of("no performer", mutated(m -> m.remove("performer"))),
                Arguments.of("pharmacist without its type",
                        mutated(m -> at(m, "/performer/0/actor").put("reference", "INPE000000321"))),
                Arguments.of("pharmacist without an id",
                        mutated(m -> at(m, "/performer/0/actor").put("reference", "Practitioner/"))),
                Arguments.of("no pharmacist", mutated(m -> at(m, "/performer/0").remove("actor"))),
                Arguments.of("pharmacy without its type",
                        mutated(m -> at(m, "/performer/0/onBehalfOf").put("reference", "PHARM-RAB-012"))),
                Arguments.of("no pharmacy", mutated(m -> at(m, "/performer/0").remove("onBehalfOf"))),

                Arguments.of("no date", mutated(m -> m.remove("whenHandedOver"))),
                Arguments.of("date without time", mutated(m -> m.put("whenHandedOver", "2026-12-06"))),
                Arguments.of("date without zone", mutated(m -> m.put("whenHandedOver", "2026-12-06T10:30:00"))),
                Arguments.of("not a date", mutated(m -> m.put("whenHandedOver", "yesterday"))),

                Arguments.of("no quantity", mutated(m -> m.remove("quantity"))),
                Arguments.of("no quantity value", mutated(m -> at(m, "/quantity").remove("value"))),
                Arguments.of("zero quantity", mutated(m -> at(m, "/quantity").put("value", 0))),
                Arguments.of("negative quantity", mutated(m -> at(m, "/quantity").put("value", -2))),

                Arguments.of("no medication", mutated(m -> m.remove("medicationCodeableConcept"))),
                Arguments.of("no medication text", mutated(m -> at(m, "/medicationCodeableConcept").remove("text"))),
                Arguments.of("empty medication text",
                        mutated(m -> at(m, "/medicationCodeableConcept").put("text", ""))),
                Arguments.of("no coding", mutated(m -> at(m, "/medicationCodeableConcept").remove("coding"))),
                Arguments.of("empty ATC code",
                        mutated(m -> at(m, "/medicationCodeableConcept/coding/0").put("code", ""))),
                Arguments.of("no ATC code",
                        mutated(m -> at(m, "/medicationCodeableConcept/coding/0").remove("code"))),

                Arguments.of("no days supply", mutated(m -> m.remove("daysSupply"))),
                Arguments.of("no days supply value", mutated(m -> at(m, "/daysSupply").remove("value"))),
                Arguments.of("zero days supply", mutated(m -> at(m, "/daysSupply").put("value", 0))),
                Arguments.of("fractional days supply", mutated(m -> at(m, "/daysSupply").put("value", 2.5))),
                Arguments.of("negative days supply", mutated(m -> at(m, "/daysSupply").put("value", -1))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unusableMessages")
    void anUnreadableMessageOrAMissingValueIsInvalid(String name, String message) {
        assertThatThrownBy(() -> mapper.parse(message))
                .isInstanceOfSatisfying(DispensationRejected.class,
                        rejected -> assertThat(rejected.reason()).isEqualTo("invalid_event"));
    }

    @Test
    void aMissingMessageIsInvalid() {
        assertThatThrownBy(() -> mapper.parse(null)).isInstanceOf(DispensationRejected.class);
    }
}
