package com.g4.msmdpclinique.integration.kafka;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;

import java.util.List;

/**
 * A Topic B message from G5 (DPI_Reference.md §4.5): the patient's whole updated dossier.
 *
 * <p><b>Provisional shape.</b> G5 has not fixed the payload yet (DPI_Reference.md §6, point 3): this envelope
 * carries our own {@code Patient} and {@code Consultation} documents, so it is reshaped here, in the reader, when
 * G5 answers. {@code source} names the G5 service ({@code ms-medical-scribe}...) and {@code version} is the
 * idempotency key of one consultation, next to the {@code encounter_id}: a version already applied is ignored.
 */
public record TopicBMessage(String source, Patient patient, List<ConsultationUpdate> consultations) {

    public record ConsultationUpdate(Long version, Consultation consultation) {
    }
}
