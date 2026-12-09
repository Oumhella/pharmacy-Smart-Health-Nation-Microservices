package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.config.OrganizationCatalog;
import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.fhir.mapper.EncounterMapper;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.repository.PatientRepository;
import com.g4.msmdpclinique.security.PermissionMatrix;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.NotFoundException;
import com.g4.msmdpclinique.web.dto.fhir.FhirEncounter;
import org.springframework.stereotype.Service;

@Service
public class EncounterCreationService {

    private final EncounterMapper mapper;
    private final OrganizationCatalog organizations;
    private final PatientRepository patients;
    private final ConsultationRepository consultations;
    private final SequenceService sequences;
    private final AuditEventService audit;

    public EncounterCreationService(EncounterMapper mapper, OrganizationCatalog organizations,
                                    PatientRepository patients, ConsultationRepository consultations,
                                    SequenceService sequences, AuditEventService audit) {
        this.mapper = mapper;
        this.organizations = organizations;
        this.patients = patients;
        this.consultations = consultations;
        this.sequences = sequences;
        this.audit = audit;
    }

    /** The caller has already passed {@code PermissionMatrixFilter}. */
    public Consultation create(FhirEncounter encounter, AuthenticatedUser caller) {
        String organizationId = mapper.organizationId(encounter);
        Consultation draft = mapper.fromFhir(encounter, organizations.find(organizationId)
                .orElseThrow(() -> new BadRequestException("Établissement inconnu : " + organizationId + ".")));
        String role = PermissionMatrix
                .grantingRole(PermissionMatrix.Operation.ENCOUNTER_CREATE, caller.matrixRoles())
                .orElse(null);

        if (!patients.existsById(draft.patientId())) {
            audit.record(AuditEventService.ACTION_CREATE, AuditEventService.OUTCOME_REFUSED, caller, role,
                    new AuditEvent.EntityRef("Consultation", null, draft.patientId()),
                    "encounter.write", "patient_not_found");
            throw new NotFoundException("Patient introuvable.");
        }

        Consultation created = consultations.insert(draft.withId(sequences.nextId("consultations", "cons")));
        audit.record(AuditEventService.ACTION_CREATE, AuditEventService.OUTCOME_SUCCESS, caller, role,
                new AuditEvent.EntityRef("Consultation", created.id(), created.patientId()),
                "encounter.write", "encounter_created");
        return created;
    }
}
