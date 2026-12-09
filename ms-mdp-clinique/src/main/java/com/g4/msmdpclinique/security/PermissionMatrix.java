package com.g4.msmdpclinique.security;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** DPI_Reference.md §4.3, limited to the operations implemented so far. */
public final class PermissionMatrix {

    public enum Operation {
        ENCOUNTER_CREATE,
        /** PATCH Encounter, doctor association only. */
        ENCOUNTER_ASSIGN_DOCTOR,
        /**
         * PATCH Encounter, status and period.end; also limited to the assigned doctor.
         */
        ENCOUNTER_UPDATE,
        /** POST Observation; also limited to the assigned doctor. */
        OBSERVATION_CREATE,
        /** POST Composition; also limited to the assigned doctor. */
        COMPOSITION_CREATE,
        /** POST MedicationRequest; also limited to the assigned doctor. */
        MEDICATION_REQUEST_CREATE,
        /** POST AllergyIntolerance; also limited to a doctor who has seen the patient. */
        ALLERGY_CREATE,
        /** GET /files/{storage_key} MinIO streaming. */
        FILES_READ,
        /** POST /files, the upload of an attachment's bytes; also limited to the consultation's assigned doctor. */
        FILES_WRITE,
        /** POST DocumentReference; also limited to the assigned doctor. */
        DOCUMENT_REFERENCE_CREATE,
        /** PUT research-consent; also limited to the patient's own dossier. */
        RESEARCH_CONSENT_UPDATE,
        // Reads. Which patient a role may read is decided by ReadPermissionFilter, not here.
        /** GET research-consent. */
        RESEARCH_CONSENT_READ,
        /** GET Patient (search by INS, or by id). */
        PATIENT_READ,
        /** GET Patient/{id}/$everything. */
        EVERYTHING_READ,
        /** GET Encounter (lists and by id). */
        ENCOUNTER_READ,
        /** GET AllergyIntolerance. */
        ALLERGY_READ,
        /** GET MedicationRequest; a pharmacist only reads active ones. */
        MEDICATION_REQUEST_READ,
        /** GET Observation, Condition, MedicationDispense, DiagnosticReport, DocumentReference, Composition. */
        CLINICAL_READ,
        /** GET AuditEvent. The S3 service client is admitted by ReadPermissionFilter, it has no role. */
        AUDIT_READ
    }

    private static final Map<Operation, Set<String>> GRANTS = Map.ofEntries(
            Map.entry(Operation.ENCOUNTER_CREATE, Set.of("RECEPTIONNISTE")),
            Map.entry(Operation.ENCOUNTER_ASSIGN_DOCTOR, Set.of("RECEPTIONNISTE")),
            Map.entry(Operation.ENCOUNTER_UPDATE, Set.of("MEDECIN")),
            Map.entry(Operation.OBSERVATION_CREATE, Set.of("MEDECIN")),
            Map.entry(Operation.COMPOSITION_CREATE, Set.of("MEDECIN")),
            Map.entry(Operation.MEDICATION_REQUEST_CREATE, Set.of("MEDECIN")),
            Map.entry(Operation.ALLERGY_CREATE, Set.of("MEDECIN")),
            // Attachments are written by the assigned doctor only for now. G5 (Exchange, Medical Scribe) will be
            // admitted with the other service clients, by their own authorization rule, not by the doctor match.
            Map.entry(Operation.FILES_WRITE, Set.of("MEDECIN")),
            Map.entry(Operation.DOCUMENT_REFERENCE_CREATE, Set.of("MEDECIN")),
            Map.entry(Operation.RESEARCH_CONSENT_UPDATE, Set.of("PATIENT")),
            Map.entry(Operation.RESEARCH_CONSENT_READ, Set.of("PATIENT")),
            Map.entry(Operation.FILES_READ, Set.of("MEDECIN", "PATIENT")),
            Map.entry(Operation.PATIENT_READ, Set.of("MEDECIN", "RECEPTIONNISTE", "PATIENT", "PHARMACIEN")),
            Map.entry(Operation.EVERYTHING_READ, Set.of("MEDECIN", "PATIENT")),
            Map.entry(Operation.ENCOUNTER_READ, Set.of("MEDECIN", "RECEPTIONNISTE", "PATIENT")),
            Map.entry(Operation.ALLERGY_READ, Set.of("MEDECIN", "PATIENT", "PHARMACIEN")),
            Map.entry(Operation.MEDICATION_REQUEST_READ, Set.of("MEDECIN", "PATIENT", "PHARMACIEN")),
            Map.entry(Operation.CLINICAL_READ, Set.of("MEDECIN", "PATIENT")),
            Map.entry(Operation.AUDIT_READ, Set.of("ANALYSTE_CERT")));

    private PermissionMatrix() {
    }

    public static boolean allows(Operation operation, String role) {
        return GRANTS.getOrDefault(operation, Set.of()).contains(role);
    }

    /**
     * Union over all the caller's roles; returns the role that grants the
     * operation, if any.
     */
    public static Optional<String> grantingRole(Operation operation, Collection<String> matrixRoles) {
        Set<String> allowed = GRANTS.getOrDefault(operation, Set.of());
        return matrixRoles.stream().filter(allowed::contains).findFirst();
    }
}
