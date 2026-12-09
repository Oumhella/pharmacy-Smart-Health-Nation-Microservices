package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.fhir.mapper.EncounterMapper;
import com.g4.msmdpclinique.security.PermissionMatrix;
import com.g4.msmdpclinique.web.ForbiddenException;
import com.g4.msmdpclinique.web.NotFoundException;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * {@code research_consent} (DPI_Reference.md §2.1.4): read and changed by the patient only, on their own
 * dossier. The read is checked and logged by {@code ReadPermissionFilter}, the change here.
 * Nothing is published on Topic A here: consent only decides whether later dossier changes are (§4.4).
 */
@Service
public class ResearchConsentService {

    private static final String SCOPE = "consent.write";
    /** The only value of {@code updated_by} the reference allows; who it was is in the AuditEvent. */
    private static final String UPDATED_BY_PATIENT = "patient";

    private final PatientReadService patients;
    private final MongoOperations mongo;
    private final AuditEventService audit;

    public ResearchConsentService(PatientReadService patients, MongoOperations mongo, AuditEventService audit) {
        this.patients = patients;
        this.mongo = mongo;
        this.audit = audit;
    }

    /** What is stored; a dossier that never carried the field has not consented (opt-in). */
    public Patient.ResearchConsent current(String ins) {
        Patient patient = patients.findByIns(ins)
                .orElseThrow(() -> new NotFoundException("Patient introuvable."));
        return Objects.requireNonNullElseGet(patient.researchConsent(),
                () -> new Patient.ResearchConsent(false, null, null));
    }

    public Patient.ResearchConsent update(String ins, boolean granted, AuthenticatedUser caller) {
        Patient patient = patients.findByIns(ins).orElse(null);
        String patientId = patient == null ? EncounterMapper.idOrNull(ins) : patient.id();
        String role = PermissionMatrix.grantingRole(PermissionMatrix.Operation.RESEARCH_CONSENT_UPDATE,
                caller.matrixRoles()).orElse(null);
        // Authorization first: another INS is refused alike whether or not it has a dossier here.
        if (role == null || !ins.equals(caller.ins())) {
            record(AuditEventService.OUTCOME_REFUSED, caller, caller.firstRole(), null, patientId,
                    "permission_denied");
            throw new ForbiddenException("Vous ne pouvez modifier que votre propre consentement.");
        }
        if (patient == null) {
            record(AuditEventService.OUTCOME_REFUSED, caller, role, null, patientId, "patient_not_found");
            throw new NotFoundException("Patient introuvable.");
        }
        // Mongo keeps milliseconds: the answer is exactly what is stored.
        Patient.ResearchConsent consent = new Patient.ResearchConsent(granted,
                Instant.now().truncatedTo(ChronoUnit.MILLIS), UPDATED_BY_PATIENT);
        mongo.updateFirst(Query.query(Criteria.where("_id").is(patient.id())),
                new Update().set("researchConsent", consent), Patient.class);
        record(AuditEventService.OUTCOME_SUCCESS, caller, role, patient.id(), patient.id(),
                granted ? "research_consent_granted" : "research_consent_revoked");
        return consent;
    }

    private void record(String outcome, AuthenticatedUser caller, String role, String entityId, String patientId,
                        String reason) {
        audit.record(AuditEventService.ACTION_UPDATE, outcome, caller, role,
                new AuditEvent.EntityRef("Patient", entityId, patientId), SCOPE, reason);
    }
}
