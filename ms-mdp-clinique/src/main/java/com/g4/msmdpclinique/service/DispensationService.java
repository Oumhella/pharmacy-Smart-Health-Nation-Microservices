package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.fhir.mapper.DispensationEventMapper;
import com.g4.msmdpclinique.integration.kafka.DispensationRejected;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * Topic C (DPI_Reference.md §4.6): G2 says a pharmacist handed a medication over, and the dispensation is
 * written into that prescription's {@code dispensations[]}, and nowhere else. A message already stored is
 * ignored; one that is refused for good is audited and re-thrown, for the dead-letter topic.
 */
@Service
public class DispensationService {

    /** The caller of every Topic C audit event: G2's service, not a user (conventions.md §4). */
    static final String GROUP_B_IDENTITY = "groupe-b.pharmacy-sentinel";
    static final String PHARMACIST_ROLE = "PHARMACIEN";
    static final String SCOPE = "dispensation.write";

    private static final Logger log = LoggerFactory.getLogger(DispensationService.class);
    private static final int MAX_ATTEMPTS = 10;

    private final DispensationEventMapper mapper;
    private final ConsultationRepository consultations;
    private final MongoOperations mongo;
    private final AuditEventService audit;
    private final DossierPublicationService dossierPublication;

    public DispensationService(DispensationEventMapper mapper, ConsultationRepository consultations,
                               MongoOperations mongo, AuditEventService audit,
                               DossierPublicationService dossierPublication) {
        this.mapper = mapper;
        this.consultations = consultations;
        this.mongo = mongo;
        this.audit = audit;
        this.dossierPublication = dossierPublication;
    }

    /**
     * @throws DispensationRejected when the message is refused for good (already audited)
     * @throws IllegalStateException when the write kept losing a race: not a refusal, so the message is redelivered
     */
    public void record(String payload) {
        DispensationEventMapper.Parsed event;
        try {
            event = mapper.parse(payload);
        } catch (DispensationRejected rejected) {
            // Nothing trustworthy to name in the audit: not even the pharmacist.
            refused(null, rejected.reason());
            throw rejected;
        }

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Consultation consultation = consultations.findFirstByPrescriptionsId(event.prescriptionId())
                    .orElse(null);
            if (consultation == null) {
                refused(event, DispensationRejected.PRESCRIPTION_NOT_FOUND);
                throw new DispensationRejected(DispensationRejected.PRESCRIPTION_NOT_FOUND,
                        "Prescription inconnue : " + event.prescriptionId());
            }
            if (alreadyRecorded(event)) {
                log.info("Dispensation {} already recorded, message ignored", event.identifier());
                return;
            }
            Consultation.Dispensation dispensation = new Consultation.Dispensation(
                    SubResourceId.next("disp", event.prescriptionId(), existingIds(consultation, event)),
                    event.identifier(),
                    new Consultation.Pharmacien(event.pharmacienInpe(), null),
                    new Consultation.Pharmacie(event.pharmacieId(), null),
                    event.whenHandedOver(), event.quantity(), event.medicament(), event.atcCode(),
                    event.daysSupply(), "completed");
            if (push(consultation, event, dispensation)) {
                succeeded(event, dispensation, consultation.patientId());
                return;
            }
            // Lost a race: another writer took the id, or stored this very message. The next pass tells which.
        }
        throw new IllegalStateException("Dispensation " + event.identifier() + " not written after "
                + MAX_ATTEMPTS + " attempts");
    }

    /** The identifier is the key of G2's message: it is unique over all prescriptions, not only this one. */
    private boolean alreadyRecorded(DispensationEventMapper.Parsed event) {
        return consultations.existsByPrescriptionsDispensationsIdentifier(event.identifier());
    }

    /**
     * One atomic {@code $push}, only while neither the identifier nor the new id is stored yet. The unique index
     * on the identifier backs it up across documents.
     */
    private boolean push(Consultation consultation, DispensationEventMapper.Parsed event,
                         Consultation.Dispensation dispensation) {
        Criteria stillFree = Criteria.where("_id").is(consultation.id())
                .and("prescriptions.id").is(event.prescriptionId())
                .and("prescriptions.dispensations.identifier").ne(event.identifier())
                .and("prescriptions.dispensations.id").ne(dispensation.id());
        Update push = new Update().push("prescriptions.$[prescription].dispensations", dispensation)
                .filterArray(Criteria.where("prescription.id").is(event.prescriptionId()));
        try {
            return mongo.updateFirst(Query.query(stillFree), push, Consultation.class).getModifiedCount() == 1;
        } catch (DuplicateKeyException replayed) {
            return false;
        }
    }

    private static List<String> existingIds(Consultation consultation, DispensationEventMapper.Parsed event) {
        return consultation.prescriptions().stream()
                .filter(prescription -> prescription != null && event.prescriptionId().equals(prescription.id()))
                .filter(prescription -> prescription.dispensations() != null)
                .flatMap(prescription -> prescription.dispensations().stream())
                .filter(Objects::nonNull)
                .map(Consultation.Dispensation::id)
                .toList();
    }

    private void succeeded(DispensationEventMapper.Parsed event, Consultation.Dispensation dispensation,
                           String patientId) {
        audit.record(AuditEventService.ACTION_CREATE, AuditEventService.OUTCOME_SUCCESS, caller(event),
                PHARMACIST_ROLE, new AuditEvent.EntityRef("MedicationDispense", dispensation.id(), patientId),
                SCOPE, "dispensation_recorded");
        dossierPublication.publishIfConsented(patientId);
    }

    /** {@code event} is null when the message could not even be read. */
    private void refused(DispensationEventMapper.Parsed event, String reason) {
        audit.record(AuditEventService.ACTION_CREATE, AuditEventService.OUTCOME_REFUSED, caller(event),
                PHARMACIST_ROLE, new AuditEvent.EntityRef("MedicationDispense", null, null), SCOPE, reason);
    }

    /** The pharmacist's INPE is the one the message declares, not a verified one. */
    private static AuthenticatedUser caller(DispensationEventMapper.Parsed event) {
        return new AuthenticatedUser("system", null, GROUP_B_IDENTITY,
                event == null ? null : event.pharmacienInpe(), null, null, List.of(), null);
    }
}
