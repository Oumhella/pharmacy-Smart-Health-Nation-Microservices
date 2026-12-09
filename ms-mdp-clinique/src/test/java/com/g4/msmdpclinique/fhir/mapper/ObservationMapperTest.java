package com.g4.msmdpclinique.fhir.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.dto.fhir.FhirObservation;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ObservationMapperTest {

    private static final String VALID = """
            {"resourceType":"Observation","id":"ignored","status":"final",
             "category":[{"coding":[{"code":"vital-signs"}]}],
             "code":{"coding":[{"code":"8867-4","display":"Heart rate"}]},
             "subject":{"reference":"Patient/pat-001"},
             "encounter":{"reference":"Encounter/cons-042"},
             "effectiveDateTime":"2026-12-05T10:05:00+01:00",
             "valueQuantity":{"value":72,"unit":"/min"}}
            """;

    private final ObjectMapper json = new ObjectMapper();
    private final ObservationMapper mapper = new ObservationMapper();

    private FhirObservation observation(Consumer<ObjectNode> change) throws Exception {
        ObjectNode node = (ObjectNode) json.readTree(VALID);
        change.accept(node);
        return json.treeToValue(node, FhirObservation.class);
    }

    @Test
    void mapsTheFhirPayloadToTheEmbeddedEntry() throws Exception {
        FhirObservation payload = observation(node -> { });

        assertThat(mapper.fromFhir(payload)).isEqualTo(new Consultation.Observation(null, "8867-4", "Heart rate",
                "vital-signs", 72, "/min", Instant.parse("2026-12-05T09:05:00Z")));
        assertThat(mapper.patientId(payload)).isEqualTo("pat-001");
        assertThat(mapper.encounterId(payload)).isEqualTo("cons-042");
    }

    @Test
    void acceptsATextValueAndTheLabelFromCodeText() throws Exception {
        Consultation.Observation mapped = mapper.fromFhir(observation(node -> {
            node.remove("valueQuantity");
            node.remove("status");
            node.put("valueString", "140/90");
            node.putObject("code").put("text", "Tension").putArray("coding").addObject().put("code", "85354-9");
        }));

        assertThat(mapped.value()).isEqualTo("140/90");
        assertThat(mapped.unit()).isNull();
        assertThat(mapped.display()).isEqualTo("Tension");
    }

    @Test
    void keepsDecimalsAndFallsBackToTheUcumCodeForTheUnit() throws Exception {
        Consultation.Observation mapped = mapper.fromFhir(observation(node ->
                node.putObject("valueQuantity").put("value", 37.8).put("code", "Cel")));

        assertThat(mapped.value()).isEqualTo(37.8);
        assertThat(mapped.unit()).isEqualTo("Cel");
    }

    @Test
    void returnsTheStoredEntryAsFhir() {
        FhirObservation returned = mapper.toFhirSummary(new Consultation.Observation("obs-cons042-03", "8867-4",
                "Heart rate", "vital-signs", 72, "/min", Instant.parse("2026-12-05T09:05:00Z")),
                "cons-042", "pat-001");

        assertThat(returned.id()).isEqualTo("obs-cons042-03");
        assertThat(returned.status()).isEqualTo("final");
        assertThat(returned.encounter().reference()).isEqualTo("Encounter/cons-042");
        assertThat(returned.valueQuantity().value()).isEqualTo(72);
        assertThat(returned.valueString()).isNull();
    }

    @Test
    void rejectsInvalidPayloads() throws Exception {
        rejected(node -> node.put("resourceType", "Encounter"), "resourceType");
        rejected(node -> node.put("status", "entered-in-error"), "status");
        rejected(node -> node.put("status", "preliminary"), "status");
        rejected(node -> node.remove("category"), "category");
        rejected(node -> node.putArray("category").addObject().putArray("coding").addObject().put("code", "other"),
                "category");
        rejected(node -> node.remove("code"), "code");
        rejected(node -> node.putObject("code").putArray("coding").addObject().put("code", "8867-4"), "display");
        rejected(node -> node.remove("effectiveDateTime"), "effectiveDateTime");
        rejected(node -> node.put("effectiveDateTime", "2026-12-05T10:05:00"), "effectiveDateTime");
        rejected(node -> node.remove("valueQuantity"), "valueQuantity");
        rejected(node -> node.put("valueString", "72"), "valueString");
        rejected(node -> node.putObject("valueQuantity").put("unit", "/min"), "valueQuantity.value");
        rejected(node -> node.putObject("valueQuantity").put("value", 1e308 * 10), "valueQuantity.value");
        rejected(node -> node.putObject("valueQuantity").put("value", 5).put("comparator", "<"), "comparator");
        rejected(node -> {
            node.remove("valueQuantity");
            node.put("valueString", " ");
        }, "valueString");
    }

    private void rejected(Consumer<ObjectNode> change, String field) throws Exception {
        FhirObservation payload = observation(change);
        assertThatThrownBy(() -> mapper.fromFhir(payload))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining(field);
    }

    @Test
    void requiresWellFormedReferences() throws Exception {
        FhirObservation noSubject = observation(node -> node.remove("subject"));
        FhirObservation wrongEncounter = observation(node -> node.putObject("encounter").put("reference", "cons-042"));

        assertThatThrownBy(() -> mapper.patientId(noSubject)).hasMessageContaining("subject.reference");
        assertThatThrownBy(() -> mapper.encounterId(wrongEncounter)).hasMessageContaining("encounter.reference");
    }
}
