package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.security.PermissionMatrix;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.ConflictException;
import com.g4.msmdpclinique.web.ForbiddenException;
import com.g4.msmdpclinique.web.NotFoundException;

/** One clinical write being decided: who asks, and how its outcome is audited (conventions.md §3 and §4). */
final class ClinicalWrite {

    private final AuditEventService audit;
    private final AuthenticatedUser caller;
    private final String grantingRole;
    private final String resource;
    private final String scope;

    ClinicalWrite(AuditEventService audit, AuthenticatedUser caller, PermissionMatrix.Operation operation,
                  String resource, String scope) {
        this.audit = audit;
        this.caller = caller;
        this.grantingRole = PermissionMatrix.grantingRole(operation, caller.matrixRoles()).orElse(null);
        this.resource = resource;
        this.scope = scope;
    }

    boolean granted() {
        return grantingRole != null;
    }

    /** Audits the refusal and returns the error, so that the call site can {@code throw} it. */
    <E extends RuntimeException> E refused(String patientId, String reason, E error) {
        audit.record(AuditEventService.ACTION_CREATE, AuditEventService.OUTCOME_REFUSED, caller,
                granted() ? grantingRole : caller.firstRole(),
                new AuditEvent.EntityRef(resource, null, patientId), scope, reason);
        return error;
    }

    void succeeded(String action, String id, String patientId, String reason) {
        audit.record(action, AuditEventService.OUTCOME_SUCCESS, caller, grantingRole,
                new AuditEvent.EntityRef(resource, id, patientId), scope, reason);
    }

    /**
     * Clinical content: written by the consultation's assigned doctor only, for its own patient, while it is
     * not cancelled. Authorization comes first, so a refused caller learns nothing about the stored values.
     */
    Consultation requireWritableConsultation(ConsultationRepository consultations, String consultationId,
                                             String patientId) {
        Consultation current = consultations.findById(consultationId).orElse(null);
        if (current == null) {
            throw refused(patientId, "encounter_not_found", new NotFoundException("Consultation introuvable."));
        }
        if (!granted()) {
            throw refused(current.patientId(), "permission_denied",
                    new ForbiddenException("Votre rôle ne permet pas cette écriture."));
        }
        if (current.doctor() == null || !caller.isPractitioner(current.doctor().inpe())) {
            throw refused(current.patientId(), "permission_denied",
                    new ForbiddenException("Seul le médecin associé à la consultation peut y écrire."));
        }
        if (!patientId.equals(current.patientId())) {
            throw refused(current.patientId(), "patient_mismatch",
                    new BadRequestException("subject ne correspond pas au patient de la consultation."));
        }
        if ("cancelled".equals(current.status())) {
            throw refused(current.patientId(), "invalid_status_transition",
                    new ConflictException("La consultation est annulée : elle n'est plus modifiable."));
        }
        return current;
    }
}
