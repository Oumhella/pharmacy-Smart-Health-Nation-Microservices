package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.fhir.mapper.MedicationRequestMapper;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.security.PermissionMatrix;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.ConflictException;
import com.g4.msmdpclinique.web.dto.fhir.FhirMedicationRequest;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.ArrayList;

/**
 * POST MedicationRequest: a new entry of {@code consultation.prescriptions[]}, by the assigned doctor.
 * Prescriptions are never edited here. Their ids are global ({@code pres-NNN}), not numbered per
 * consultation (conventions.md §1).
 */
@Service
public class MedicationRequestWriteService {

    private static final int MAX_ATTEMPTS = 10;

    private final MedicationRequestMapper mapper;
    private final ConsultationRepository consultations;
    private final MongoOperations mongo;
    private final SequenceService sequences;
    private final AuditEventService audit;
    private final DossierPublicationService dossierPublication;

    public MedicationRequestWriteService(MedicationRequestMapper mapper, ConsultationRepository consultations,
                                         MongoOperations mongo, SequenceService sequences,
                                         AuditEventService audit, DossierPublicationService dossierPublication) {
        this.mapper = mapper;
        this.consultations = consultations;
        this.mongo = mongo;
        this.sequences = sequences;
        this.audit = audit;
        this.dossierPublication = dossierPublication;
    }

    public record Recorded(Consultation.Prescription prescription, Consultation consultation) {
    }

    /** The caller has already passed {@code PermissionMatrixFilter}. */
    public Recorded create(FhirMedicationRequest payload, AuthenticatedUser caller) {
        Consultation.Prescription draft = mapper.fromFhir(payload);
        String consultationId = mapper.encounterId(payload);
        String patientId = mapper.patientId(payload);
        String requester = mapper.requesterInpe(payload);
        ClinicalWrite write = new ClinicalWrite(audit, caller,
                PermissionMatrix.Operation.MEDICATION_REQUEST_CREATE, "MedicationRequest",
                "medicationrequest.write");

        Consultation.Prescription prescription = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Consultation current = write.requireWritableConsultation(consultations, consultationId, patientId);
            if (requester != null && !caller.isPractitioner(requester)) {
                throw write.refused(current.patientId(), "requester_mismatch",
                        new BadRequestException("requester doit être le médecin associé à la consultation."));
            }
            // Numbered only once the caller is known to be allowed, so refusals use up no id.
            if (prescription == null) {
                prescription = draft.withId(nextId());
            }
            Criteria stillAllowed = Criteria.where("_id").is(current.id())
                    .and("status").is(current.status())
                    .and("doctor.inpe").is(caller.inpe());
            if (mongo.updateFirst(Query.query(stillAllowed), new Update().push("prescriptions", prescription),
                    Consultation.class).getModifiedCount() == 1) {
                write.succeeded(AuditEventService.ACTION_CREATE, prescription.id(), current.patientId(),
                        "medicationrequest_created");
                dossierPublication.publishIfConsented(current.patientId());
                return new Recorded(prescription, current);
            }
        }
        throw write.refused(patientId, "concurrent_update",
                new ConflictException("La consultation a été modifiée entre-temps. Réessayez."));
    }

    private String nextId() {
        return sequences.nextId("prescriptions", "pres", () -> mongo
                .getCollection(mongo.getCollectionName(Consultation.class))
                .distinct("prescriptions.id", String.class)
                .into(new ArrayList<>()));
    }
}
