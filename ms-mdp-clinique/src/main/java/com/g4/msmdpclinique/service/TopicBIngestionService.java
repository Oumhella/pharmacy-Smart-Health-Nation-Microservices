package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.integration.kafka.TopicBMessage;
import com.g4.msmdpclinique.integration.kafka.TopicBMessageReader;
import com.g4.msmdpclinique.integration.kafka.TopicBRejected;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.repository.PatientRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.springframework.data.mongodb.core.query.Criteria.where;

/**
 * Topic B (DPI_Reference.md §4.5): G5 sends a patient's whole updated dossier. The patient and the consultations
 * are upserted, the consume is audited, and the dossier goes to Topic A when the patient consented.
 *
 * <p>What S4 owns is never overwritten by G5's copy: the patient's {@code insurance} and {@code research_consent}
 * (a new patient starts without consent, whatever the message says), and the {@code dispensations[]} of each
 * prescription, written by Topic C. Writes are targeted {@code $set}s of the other fields, never a save of the
 * whole document, so what the entities do not map ({@code compte_rendu_history}) is kept too. A consultation
 * whose version is not above the one already applied is ignored; a message made only of such consultations is a
 * replay and writes, audits and publishes nothing.
 */
@Service
public class TopicBIngestionService {

    /** The caller of every Topic B audit event is a G5 service, not a user (conventions.md §4). */
    static final String GROUP_E_PREFIX = "groupe-e.";
    static final String UNKNOWN_SOURCE = "unknown";
    static final String SCOPE = "dossier.sync";
    static final String REASON = "dossier_ingested";

    private static final Logger log = LoggerFactory.getLogger(TopicBIngestionService.class);

    private final TopicBMessageReader reader;
    private final TopicBOffsetStore offsets;
    private final PatientRepository patients;
    private final ConsultationRepository consultations;
    private final MongoOperations mongo;
    private final AuditEventService audit;
    private final DossierPublicationService dossierPublication;

    public TopicBIngestionService(TopicBMessageReader reader, TopicBOffsetStore offsets, PatientRepository patients,
                                  ConsultationRepository consultations, MongoOperations mongo,
                                  AuditEventService audit, DossierPublicationService dossierPublication) {
        this.reader = reader;
        this.offsets = offsets;
        this.patients = patients;
        this.consultations = consultations;
        this.mongo = mongo;
        this.audit = audit;
        this.dossierPublication = dossierPublication;
    }

    /**
     * @throws TopicBRejected when the message is refused for good (already audited)
     */
    public void ingest(String payload) {
        TopicBMessage message;
        try {
            message = reader.read(payload);
        } catch (TopicBRejected rejected) {
            refused(rejected.source(), null);
            throw rejected;
        }
        Patient patient = message.patient();
        String source = message.source();

        // Everything that can refuse the message is checked before the first write.
        patients.findByIns(patient.ins()).filter(other -> !other.id().equals(patient.id())).ifPresent(other -> {
            throw rejected(source, patient.id(), "patient.ins appartient à un autre dossier.");
        });
        List<Pending> pending = new ArrayList<>();
        List<TopicBMessage.ConsultationUpdate> updates = message.consultations() == null
                ? List.of() : message.consultations();
        for (TopicBMessage.ConsultationUpdate update : updates) {
            Consultation incoming = update.consultation();
            Long applied = offsets.lastVersion(incoming.id());
            if (applied != null && update.version() <= applied) {
                continue;
            }
            Consultation stored = consultations.findById(incoming.id()).orElse(null);
            if (stored != null && !patient.id().equals(stored.patientId())) {
                throw rejected(source, patient.id(),
                        "La consultation " + incoming.id() + " appartient à un autre patient.");
            }
            pending.add(new Pending(update.version(), merge(incoming, stored)));
        }
        if (!updates.isEmpty() && pending.isEmpty()) {
            log.info("Topic B message for patient {} already applied, ignored", patient.id());
            return;
        }

        boolean created = upsert(patient);
        for (Pending next : pending) {
            upsert(next.consultation());
            offsets.advance(next.consultation().id(), next.version());
        }
        audit.record(created ? AuditEventService.ACTION_CREATE : AuditEventService.ACTION_UPDATE,
                AuditEventService.OUTCOME_SUCCESS, caller(source), null,
                new AuditEvent.EntityRef("Patient", patient.id(), patient.id()), SCOPE, REASON);
        dossierPublication.publishIfConsented(patient.id());
    }

    /** G5's consultation, with the dispensations Topic C stored: G5 does not write them. */
    private static Consultation merge(Consultation incoming, Consultation stored) {
        Map<String, List<Consultation.Dispensation>> dispensed = new HashMap<>();
        Map<String, Consultation.Prescription> storedPrescriptions = new HashMap<>();
        if (stored != null && stored.prescriptions() != null) {
            for (Consultation.Prescription prescription : stored.prescriptions()) {
                if (prescription != null && prescription.dispensations() != null
                        && !prescription.dispensations().isEmpty()) {
                    dispensed.put(prescription.id(), prescription.dispensations());
                    storedPrescriptions.put(prescription.id(), prescription);
                }
            }
        }
        List<Consultation.Prescription> prescriptions = new ArrayList<>();
        for (Consultation.Prescription prescription : orEmpty(incoming.prescriptions())) {
            if (prescription != null) {
                prescriptions.add(prescription.withDispensations(dispensed.remove(prescription.id())));
                storedPrescriptions.remove(prescription.id());
            }
        }
        // A prescription G5 left out is gone, unless it holds a dispensation: that history is kept.
        prescriptions.addAll(storedPrescriptions.values());

        return new Consultation(incoming.id(), incoming.patientId(), incoming.status(), incoming.encounterClass(),
                incoming.type(), incoming.motif(), incoming.startDate(), incoming.endDate(), incoming.doctor(),
                incoming.organization(), orEmpty(incoming.observations()), orEmpty(incoming.diagnoses()),
                orEmpty(incoming.procedures()), prescriptions, incoming.compteRendu(),
                orEmpty(incoming.attachedDocuments()));
    }

    /** Sets G5's fields only. Insurance and consent are left alone; a new patient starts without consent. */
    private boolean upsert(Patient patient) {
        Update update = new Update()
                .set("ins", patient.ins())
                .set("cin", patient.cin())
                .set("active", patient.active())
                .set("nom", patient.nom())
                .set("prenom", patient.prenom())
                .set("gender", patient.gender())
                .set("birthDate", patient.birthDate())
                .set("address", patient.address())
                .set("ville", patient.ville())
                .set("phoneNumber", patient.phoneNumber())
                .set("email", patient.email())
                .set("allergies", orEmpty(patient.allergies()))
                .set("conditions", orEmpty(patient.conditions()))
                .setOnInsert("researchConsent", new Patient.ResearchConsent(false, Instant.now(), "system"));
        return mongo.upsert(Query.query(where("_id").is(patient.id())), update, Patient.class)
                .getUpsertedId() != null;
    }

    /** Sets G5's fields only, so what the entity does not map (compte_rendu_history) stays. */
    private void upsert(Consultation consultation) {
        Update update = new Update()
                .set("patientId", consultation.patientId())
                .set("status", consultation.status())
                .set("encounterClass", consultation.encounterClass())
                .set("type", consultation.type())
                .set("motif", consultation.motif())
                .set("startDate", consultation.startDate())
                .set("endDate", consultation.endDate())
                .set("doctor", consultation.doctor())
                .set("organization", consultation.organization())
                .set("observations", consultation.observations())
                .set("diagnoses", consultation.diagnoses())
                .set("procedures", consultation.procedures())
                .set("prescriptions", consultation.prescriptions())
                .set("compteRendu", consultation.compteRendu())
                .set("attachedDocuments", consultation.attachedDocuments());
        mongo.upsert(Query.query(where("_id").is(consultation.id())), update, Consultation.class);
    }

    private TopicBRejected rejected(String source, String patientId, String message) {
        refused(source, patientId);
        return new TopicBRejected(source, message);
    }

    /** {@code patientId} is null when the message could not even be read. */
    private void refused(String source, String patientId) {
        audit.record(AuditEventService.ACTION_UPDATE, AuditEventService.OUTCOME_REFUSED, caller(source), null,
                new AuditEvent.EntityRef("Patient", null, patientId), SCOPE, TopicBRejected.INVALID_EVENT);
    }

    /** The service the message declares, not a verified one. */
    private static AuthenticatedUser caller(String source) {
        String name = source == null || source.isBlank() ? UNKNOWN_SOURCE : source;
        return new AuthenticatedUser("system", null, GROUP_E_PREFIX + name, null, null, null, List.of(), null);
    }

    private static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }

    private record Pending(long version, Consultation consultation) {
    }
}
