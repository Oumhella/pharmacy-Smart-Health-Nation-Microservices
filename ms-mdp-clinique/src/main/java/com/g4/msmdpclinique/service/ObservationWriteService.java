package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.fhir.mapper.ObservationMapper;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.security.PermissionMatrix;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.ConflictException;
import com.g4.msmdpclinique.web.ForbiddenException;
import com.g4.msmdpclinique.web.NotFoundException;
import com.g4.msmdpclinique.web.dto.fhir.FhirObservation;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * POST Observation. Only the consultation's assigned doctor may add one, on any consultation that is not
 * cancelled (a late result on a finished one is normal). Observations are append-only.
 */
@Service
public class ObservationWriteService {

    /** Each lost race means another write got through, so this is far above any realistic contention. */
    private static final int MAX_ATTEMPTS = 10;

    private final ObservationMapper mapper;
    private final ConsultationRepository consultations;
    private final MongoOperations mongo;
    private final AuditEventService audit;
    private final DossierPublicationService dossierPublication;

    public ObservationWriteService(ObservationMapper mapper, ConsultationRepository consultations,
                                   MongoOperations mongo, AuditEventService audit,
                                   DossierPublicationService dossierPublication) {
        this.mapper = mapper;
        this.consultations = consultations;
        this.mongo = mongo;
        this.audit = audit;
        this.dossierPublication = dossierPublication;
    }

    public record Recorded(Consultation.Observation observation, String consultationId, String patientId) {
    }

    /** The caller has already passed {@code PermissionMatrixFilter}. */
    public Recorded create(FhirObservation payload, AuthenticatedUser caller) {
        Consultation.Observation draft = mapper.fromFhir(payload);
        String consultationId = mapper.encounterId(payload);
        String patientId = mapper.patientId(payload);
        String grantingRole = PermissionMatrix
                .grantingRole(PermissionMatrix.Operation.OBSERVATION_CREATE, caller.matrixRoles())
                .orElse(null);
        String auditRole = grantingRole != null ? grantingRole : caller.firstRole();

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Consultation current = consultations.findById(consultationId).orElse(null);
            if (current == null) {
                refused(caller, auditRole, patientId, "encounter_not_found");
                throw new NotFoundException("Consultation introuvable.");
            }
            // Authorization first, so that a refused caller learns nothing about the stored values.
            if (grantingRole == null) {
                refused(caller, auditRole, current.patientId(), "permission_denied");
                throw new ForbiddenException("Votre rôle ne permet pas d'ajouter une observation.");
            }
            if (current.doctor() == null || !caller.isPractitioner(current.doctor().inpe())) {
                refused(caller, auditRole, current.patientId(), "permission_denied");
                throw new ForbiddenException("Seul le médecin associé à la consultation peut y écrire.");
            }
            if (!patientId.equals(current.patientId())) {
                refused(caller, auditRole, current.patientId(), "patient_mismatch");
                throw new BadRequestException("subject ne correspond pas au patient de la consultation.");
            }
            if ("cancelled".equals(current.status())) {
                refused(caller, auditRole, current.patientId(), "invalid_status_transition");
                throw new ConflictException("La consultation est annulée : elle n'est plus modifiable.");
            }

            Consultation.Observation observation = draft.withId(SubResourceId.next("obs", current.id(),
                    existingIds(current)));
            if (append(current, observation, caller)) {
                audit.record(AuditEventService.ACTION_CREATE, AuditEventService.OUTCOME_SUCCESS, caller,
                        grantingRole, entity(observation.id(), current.patientId()),
                        "observation.write", "observation_created");
                dossierPublication.publishIfConsented(current.patientId());
                return new Recorded(observation, current.id(), current.patientId());
            }
        }
        refused(caller, auditRole, patientId, "concurrent_update");
        throw new ConflictException("La consultation a été modifiée entre-temps. Réessayez.");
    }

    /**
     * One atomic {@code $push}, never a save of the whole document. The conditions are repeated in the write:
     * same status, same doctor, and the new id still free. False when a concurrent write got in first.
     */
    private boolean append(Consultation current, Consultation.Observation observation, AuthenticatedUser caller) {
        Criteria stillAllowed = Criteria.where("_id").is(current.id())
                .and("status").is(current.status())
                .and("doctor.inpe").is(caller.inpe())
                .and("observations.id").ne(observation.id());
        return mongo.updateFirst(Query.query(stillAllowed), new Update().push("observations", observation),
                Consultation.class).getModifiedCount() == 1;
    }

    private static List<String> existingIds(Consultation consultation) {
        return consultation.observations() == null ? List.of() : consultation.observations().stream()
                .filter(Objects::nonNull)
                .map(Consultation.Observation::id)
                .toList();
    }

    private void refused(AuthenticatedUser caller, String role, String patientId, String reason) {
        audit.record(AuditEventService.ACTION_CREATE, AuditEventService.OUTCOME_REFUSED, caller, role,
                entity(null, patientId), "observation.write", reason);
    }

    private static AuditEvent.EntityRef entity(String observationId, String patientId) {
        return new AuditEvent.EntityRef("Observation", observationId, patientId);
    }
}
