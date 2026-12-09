package com.g4.msmdpclinique.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.integration.kafka.TopicAProducer;
import com.g4.msmdpclinique.repository.PatientRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Topic A (DPI_Reference.md §4.4): after a durable change to a patient's dossier, publishes the whole dossier,
 * if (and only if) the patient granted {@code research_consent}. Called by every service that writes clinical
 * data, once the write is stored and audited.
 *
 * <p>Best effort: the write has already happened, so a failure here is logged and never reaches the caller. The
 * dossier published is always the latest one, so a missed message is made up for by the next change.
 */
@Service
public class DossierPublicationService {

    private static final Logger log = LoggerFactory.getLogger(DossierPublicationService.class);

    private final PatientRepository patients;
    private final EverythingService everything;
    private final ObjectMapper json;
    private final TopicAProducer topicA;

    public DossierPublicationService(PatientRepository patients, EverythingService everything, ObjectMapper json,
                                     TopicAProducer topicA) {
        this.patients = patients;
        this.everything = everything;
        this.json = json;
        this.topicA = topicA;
    }

    public void publishIfConsented(String patientId) {
        try {
            Patient patient = patients.findById(patientId).orElse(null);
            if (patient == null || patient.researchConsent() == null || !patient.researchConsent().granted()) {
                return;
            }
            String key = patient.ins();
            if (key == null || key.isBlank()) {
                log.warn("Patient {} has no INS: its dossier is keyed by its S4 id on Topic A", patientId);
                key = patient.id();
            }
            topicA.send(key, json.writeValueAsString(everything.assembleForResearch(patient.id())));
        } catch (Exception failure) {
            log.warn("Dossier of patient {} not published on Topic A", patientId, failure);
        }
    }
}
