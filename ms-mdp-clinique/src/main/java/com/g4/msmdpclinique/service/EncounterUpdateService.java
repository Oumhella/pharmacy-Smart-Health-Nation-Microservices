package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.fhir.mapper.EncounterMapper;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.security.PermissionMatrix;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.ConflictException;
import com.g4.msmdpclinique.web.ForbiddenException;
import com.g4.msmdpclinique.web.NotFoundException;
import com.g4.msmdpclinique.web.dto.fhir.FhirEncounter;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Optional;

/**
 * PATCH Encounter. One intention per request: either the doctor association (reception) or status /
 * period.end (the assigned doctor only). A cancelled consultation is closed to both. A finished one only
 * accepts a correction of period.end by its doctor: it is never reopened or reassigned.
 */
@Service
public class EncounterUpdateService {

    private static final String FINISHED = "finished";
    private static final String CANCELLED = "cancelled";

    private final EncounterMapper mapper;
    private final ConsultationRepository consultations;
    private final MongoOperations mongo;
    private final AuditEventService audit;

    public EncounterUpdateService(EncounterMapper mapper, ConsultationRepository consultations,
                                  MongoOperations mongo, AuditEventService audit) {
        this.mapper = mapper;
        this.consultations = consultations;
        this.mongo = mongo;
        this.audit = audit;
    }

    /** The caller has already passed {@code PermissionMatrixFilter}, which only checks for either role. */
    public Consultation update(String id, FhirEncounter patch, AuthenticatedUser caller) {
        mapper.requireEncounter(patch);
        boolean association = patch.participant() != null;
        boolean fields = patch.status() != null || (patch.period() != null && patch.period().end() != null);
        if (association == fields) {
            throw new BadRequestException(
                    "La requête doit contenir soit participant, soit status et/ou period.end.");
        }
        PermissionMatrix.Operation operation = association
                ? PermissionMatrix.Operation.ENCOUNTER_ASSIGN_DOCTOR
                : PermissionMatrix.Operation.ENCOUNTER_UPDATE;
        String grantingRole = PermissionMatrix.grantingRole(operation, caller.matrixRoles()).orElse(null);
        String auditRole = grantingRole != null ? grantingRole : caller.firstRole();

        Consultation current = consultations.findById(id).orElse(null);
        if (current == null) {
            refused(caller, auditRole, new AuditEvent.EntityRef("Consultation", EncounterMapper.idOrNull(id), null),
                    "encounter_not_found");
            throw new NotFoundException("Consultation introuvable.");
        }
        AuditEvent.EntityRef entity = new AuditEvent.EntityRef("Consultation", current.id(), current.patientId());

        // Authorization first, so that a refused caller learns nothing about the stored values.
        if (grantingRole == null) {
            refused(caller, auditRole, entity, "permission_denied");
            throw new ForbiddenException(association
                    ? "Votre rôle ne permet pas d'associer un médecin."
                    : "Votre rôle ne permet pas de modifier le statut ou la fin de la consultation.");
        }
        if (!association && !isAssignedDoctor(current, caller)) {
            refused(caller, auditRole, entity, "permission_denied");
            throw new ForbiddenException("Seul le médecin associé à la consultation peut la modifier.");
        }
        mapper.changedImmutableField(patch, current).ifPresent(field -> {
            refused(caller, auditRole, entity, "forbidden_field");
            throw new BadRequestException("Le champ " + field + " ne peut pas être modifié.");
        });
        String status = association ? null : mapper.statusChange(patch);
        closedReason(current, association, status).ifPresent(message -> {
            refused(caller, auditRole, entity, "invalid_status_transition");
            throw new ConflictException(message);
        });

        Update change = association
                ? new Update().set("doctor", mapper.doctorFromParticipant(patch))
                : fieldChange(patch, status, current);

        // The conditions are repeated in the write itself, so that a concurrent PATCH cannot slip in between:
        // the status must still be the one the decision above was taken on.
        Criteria stillAllowed = Criteria.where("_id").is(current.id()).and("status").is(current.status());
        if (!association) {
            stillAllowed = stillAllowed.and("doctor.inpe").is(caller.inpe());
        }
        Consultation updated = mongo.findAndModify(Query.query(stillAllowed), change,
                FindAndModifyOptions.options().returnNew(true), Consultation.class);
        if (updated == null) {
            refused(caller, auditRole, entity, "invalid_status_transition");
            throw new ConflictException("La consultation a été modifiée entre-temps. Réessayez.");
        }

        audit.record(AuditEventService.ACTION_UPDATE, AuditEventService.OUTCOME_SUCCESS, caller, grantingRole,
                entity, "encounter.write", association ? "doctor_assigned" : "encounter_updated");
        return updated;
    }

    /** Why the consultation's state forbids this change, if it does. {@code status} is the requested one. */
    private static Optional<String> closedReason(Consultation current, boolean association, String status) {
        if (CANCELLED.equals(current.status())) {
            return Optional.of("La consultation est annulée : elle n'est plus modifiable.");
        }
        if (!FINISHED.equals(current.status())) {
            return Optional.empty();
        }
        if (association) {
            return Optional.of("La consultation est terminée : le médecin ne peut plus être associé.");
        }
        if (status != null && !FINISHED.equals(status)) {
            return Optional.of("Une consultation terminée ne change plus de statut : seule sa fin est corrigeable.");
        }
        return Optional.empty();
    }

    private Update fieldChange(FhirEncounter patch, String status, Consultation current) {
        Instant end = mapper.endChange(patch, current.startDate());
        if (FINISHED.equals(status) && end == null && current.endDate() == null) {
            throw new BadRequestException("period.end est obligatoire pour terminer la consultation.");
        }
        Update change = new Update();
        if (status != null) {
            change.set("status", status);
        }
        if (end != null) {
            change.set("endDate", end);
        }
        return change;
    }

    private static boolean isAssignedDoctor(Consultation consultation, AuthenticatedUser caller) {
        return consultation.doctor() != null && caller.isPractitioner(consultation.doctor().inpe());
    }

    private void refused(AuthenticatedUser caller, String role, AuditEvent.EntityRef entity, String reason) {
        audit.record(AuditEventService.ACTION_UPDATE, AuditEventService.OUTCOME_REFUSED, caller, role, entity,
                "encounter.write", reason);
    }
}
