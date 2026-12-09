package com.g4.msmdpclinique.fhir.mapper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.integration.kafka.DispensationEvent;
import com.g4.msmdpclinique.integration.kafka.DispensationRejected;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

import static com.g4.msmdpclinique.fhir.mapper.FhirValues.instant;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.isBlank;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.referencedId;

/**
 * Reads the nine required values of a Topic C message (DPI_Reference.md §4.6). Anything else in the message is
 * ignored, and nothing is checked beyond the shape of those nine values.
 */
@Component
public class DispensationEventMapper {

    private static final Pattern PRESCRIPTION = Pattern.compile("MedicationRequest/([A-Za-z0-9.-]{1,64})");
    // The INPE is kept as sent (any non-empty value): G2 and the seed do not use the same format yet.
    private static final Pattern PRACTITIONER = Pattern.compile("Practitioner/([^/\\s]{1,64})");
    private static final Pattern ORGANIZATION = Pattern.compile("Organization/([^/\\s]{1,64})");

    private final ObjectMapper json;

    public DispensationEventMapper(ObjectMapper json) {
        // A message carries many values we do not read (units, systems, subject...): never refuse for them.
        this.json = json.copy().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    /** The nine values, in the shape they are stored. */
    public record Parsed(String identifier, String prescriptionId, String pharmacienInpe, String pharmacieId,
                         Instant whenHandedOver, double quantity, String medicament, String atcCode,
                         int daysSupply) {
    }

    /** @throws DispensationRejected {@code invalid_event} when the message is unreadable or a value is missing */
    public Parsed parse(String payload) {
        DispensationEvent event;
        try {
            event = payload == null ? null : json.readValue(payload, DispensationEvent.class);
        } catch (JsonProcessingException e) {
            throw invalid("Message illisible : " + e.getOriginalMessage());
        }
        if (event == null) {
            throw invalid("Message vide.");
        }
        try {
            return read(event);
        } catch (BadRequestException e) {
            throw invalid(e.getMessage());
        }
    }

    private static Parsed read(DispensationEvent event) {
        if (!"MedicationDispense".equals(event.resourceType())) {
            throw new BadRequestException("resourceType doit valoir « MedicationDispense ».");
        }
        DispensationEvent.Identifier id = first(event.identifier());
        String identifier = id == null ? null : id.value();
        if (isBlank(identifier)) {
            throw new BadRequestException("identifier[0].value est obligatoire.");
        }
        FhirTypes.Reference prescription = first(event.authorizingPrescription());
        String prescriptionId = referencedId(prescription == null ? null : prescription.reference(), PRESCRIPTION,
                "authorizingPrescription[0].reference", "MedicationRequest/{id}");

        DispensationEvent.Performer performer = first(event.performer());
        String inpe = referencedId(performer == null || performer.actor() == null
                        ? null : performer.actor().reference(), PRACTITIONER,
                "performer[0].actor.reference", "Practitioner/{inpe}");
        String pharmacie = referencedId(performer.onBehalfOf() == null
                        ? null : performer.onBehalfOf().reference(), ORGANIZATION,
                "performer[0].onBehalfOf.reference", "Organization/{id}");

        if (isBlank(event.whenHandedOver())) {
            throw new BadRequestException("whenHandedOver est obligatoire.");
        }
        Instant whenHandedOver = instant(event.whenHandedOver(), "whenHandedOver");

        if (event.quantity() == null || !positive(event.quantity().value())) {
            throw new BadRequestException("quantity.value doit être un nombre strictement positif.");
        }
        FhirTypes.CodeableConcept medication = event.medicationCodeableConcept();
        if (medication == null || isBlank(medication.text())) {
            throw new BadRequestException("medicationCodeableConcept.text est obligatoire.");
        }
        FhirTypes.Coding coding = first(medication.coding());
        if (coding == null || isBlank(coding.code())) {
            throw new BadRequestException("medicationCodeableConcept.coding[0].code (ATC) est obligatoire.");
        }
        Double days = event.daysSupply() == null ? null : event.daysSupply().value();
        if (!positive(days) || days != Math.rint(days) || days > Integer.MAX_VALUE) {
            throw new BadRequestException("daysSupply.value doit être un entier strictement positif.");
        }
        return new Parsed(identifier, prescriptionId, inpe, pharmacie, whenHandedOver,
                event.quantity().value(), medication.text(), coding.code(), days.intValue());
    }

    /** Only the first entry of a list is read, as the contract names {@code [0]}; the others are ignored. */
    private static <T> T first(List<T> values) {
        return values == null || values.isEmpty() ? null : values.get(0);
    }

    private static boolean positive(Double value) {
        return value != null && Double.isFinite(value) && value > 0;
    }

    private static DispensationRejected invalid(String message) {
        return new DispensationRejected(DispensationRejected.INVALID_EVENT, message);
    }
}
