package com.g4.msmdpclinique.integration.kafka;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads a Topic B message and checks that it can be stored: the values every later step relies on (the keys, and
 * the fields DPI_Reference.md §2 marks mandatory that the read side cannot do without). Nothing else is checked.
 * When G5 fixes its payload, this is the one place that changes.
 */
@Component
public class TopicBMessageReader {

    private static final Pattern SOURCE = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    private final ObjectMapper json;

    public TopicBMessageReader(ObjectMapper json) {
        // A dossier carries many values we do not store: never refuse for them.
        this.json = json.copy().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }

    /** @throws TopicBRejected when the message is unreadable or cannot be stored */
    public TopicBMessage read(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new TopicBRejected(null, "Message vide.");
        }
        TopicBMessage message;
        try {
            message = json.readValue(payload, TopicBMessage.class);
        } catch (JsonProcessingException e) {
            throw new TopicBRejected(null, "Message illisible : " + e.getOriginalMessage());
        }
        if (message == null) {
            throw new TopicBRejected(null, "Message vide.");
        }
        String source = message.source() != null && SOURCE.matcher(message.source()).matches()
                ? message.source() : null;
        try {
            check(message);
        } catch (IllegalArgumentException invalid) {
            throw new TopicBRejected(source, invalid.getMessage());
        }
        return message;
    }

    private static void check(TopicBMessage message) {
        Patient patient = message.patient();
        require(patient != null, "patient est obligatoire.");
        require(!isBlank(patient.id()), "patient.id est obligatoire.");
        require(!isBlank(patient.ins()), "patient.ins est obligatoire.");
        require(!isBlank(patient.nom()) && !isBlank(patient.prenom()), "patient.nom et patient.prenom sont obligatoires.");
        require(!isBlank(patient.gender()) && patient.birthDate() != null,
                "patient.gender et patient.birthDate sont obligatoires.");

        List<TopicBMessage.ConsultationUpdate> updates = message.consultations();
        if (updates == null) {
            return;
        }
        Set<String> seen = new HashSet<>();
        for (TopicBMessage.ConsultationUpdate update : updates) {
            require(update != null && update.consultation() != null, "Une consultation est vide.");
            Consultation consultation = update.consultation();
            require(!isBlank(consultation.id()), "consultation.id est obligatoire.");
            require(update.version() != null && update.version() >= 0,
                    "version est obligatoire (entier positif) pour " + consultation.id() + ".");
            require(patient.id().equals(consultation.patientId()),
                    "La consultation " + consultation.id() + " n'appartient pas au patient " + patient.id() + ".");
            require(!isBlank(consultation.status()) && !isBlank(consultation.encounterClass())
                            && consultation.startDate() != null,
                    "status, class et startDate sont obligatoires pour " + consultation.id() + ".");
            require(seen.add(consultation.id()), "La consultation " + consultation.id() + " figure deux fois.");
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
