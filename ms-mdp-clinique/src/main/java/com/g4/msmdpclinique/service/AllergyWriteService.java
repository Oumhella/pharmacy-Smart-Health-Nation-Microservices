package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.fhir.mapper.AllergyIntoleranceMapper;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.security.PermissionMatrix;
import com.g4.msmdpclinique.web.ConflictException;
import com.g4.msmdpclinique.web.ForbiddenException;
import com.g4.msmdpclinique.web.NotFoundException;
import com.g4.msmdpclinique.web.dto.fhir.FhirAllergyIntolerance;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * POST AllergyIntolerance: a new entry of {@code patient.allergies[]}. Written by a doctor who has at least
 * one consultation with the patient that is not cancelled (conventions.md §3).
 */
@Service
public class AllergyWriteService {

    private static final int MAX_ATTEMPTS = 10;

    private final AllergyIntoleranceMapper mapper;
    private final PatientReadService patients;
    private final ConsultationRepository consultations;
    private final MongoOperations mongo;
    private final AuditEventService audit;
    private final DossierPublicationService dossierPublication;

    public AllergyWriteService(AllergyIntoleranceMapper mapper, PatientReadService patients,
                               ConsultationRepository consultations, MongoOperations mongo,
                               AuditEventService audit, DossierPublicationService dossierPublication) {
        this.mapper = mapper;
        this.patients = patients;
        this.consultations = consultations;
        this.mongo = mongo;
        this.audit = audit;
        this.dossierPublication = dossierPublication;
    }

    public record Recorded(Patient.Allergy allergy, String patientId) {
    }

    /** The caller has already passed {@code PermissionMatrixFilter}. */
    public Recorded create(FhirAllergyIntolerance payload, AuthenticatedUser caller) {
        Patient.Allergy draft = mapper.fromFhir(payload);
        String idOrIns = mapper.patientId(payload);
        ClinicalWrite write = new ClinicalWrite(audit, caller, PermissionMatrix.Operation.ALLERGY_CREATE,
                "AllergyIntolerance", "allergy.write");

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Patient patient;
            try {
                patient = patients.getByIdOrIns(idOrIns);
            } catch (NotFoundException e) {
                throw write.refused(idOrIns, "patient_not_found", new NotFoundException("Patient introuvable."));
            }
            if (!write.granted()) {
                throw write.refused(patient.id(), "permission_denied",
                        new ForbiddenException("Votre rôle ne permet pas cette écriture."));
            }
            // The null check matters: querying for a null inpe would match consultations with no doctor.
            if (caller.inpe() == null || !consultations.existsByPatientIdAndDoctorInpeAndStatusNot(
                    patient.id(), caller.inpe(), "cancelled")) {
                throw write.refused(patient.id(), "no_prior_encounter",
                        new ForbiddenException("Aucune consultation avec ce patient."));
            }
            Patient.Allergy allergy = draft.withId(SubResourceId.next("all", patient.id(), existingIds(patient)));
            // One atomic $push, only while the new id is still free.
            Criteria idFree = Criteria.where("_id").is(patient.id()).and("allergies.id").ne(allergy.id());
            if (mongo.updateFirst(Query.query(idFree), new Update().push("allergies", allergy), Patient.class)
                    .getModifiedCount() == 1) {
                write.succeeded(AuditEventService.ACTION_CREATE, allergy.id(), patient.id(), "allergy_created");
                dossierPublication.publishIfConsented(patient.id());
                return new Recorded(allergy, patient.id());
            }
        }
        throw write.refused(idOrIns, "concurrent_update",
                new ConflictException("Le dossier a été modifié entre-temps. Réessayez."));
    }

    private static List<String> existingIds(Patient patient) {
        return patient.allergies() == null ? List.of() : patient.allergies().stream()
                .filter(Objects::nonNull)
                .map(Patient.Allergy::id)
                .toList();
    }
}
