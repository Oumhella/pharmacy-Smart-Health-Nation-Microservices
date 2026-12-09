package com.g4.msmdpclinique.security;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.ALLERGY_CREATE;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.ALLERGY_READ;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.AUDIT_READ;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.CLINICAL_READ;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.ENCOUNTER_READ;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.EVERYTHING_READ;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.FILES_READ;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.MEDICATION_REQUEST_READ;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.PATIENT_READ;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.COMPOSITION_CREATE;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.ENCOUNTER_ASSIGN_DOCTOR;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.ENCOUNTER_CREATE;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.ENCOUNTER_UPDATE;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.MEDICATION_REQUEST_CREATE;
import static com.g4.msmdpclinique.security.PermissionMatrix.Operation.OBSERVATION_CREATE;
import static org.assertj.core.api.Assertions.assertThat;

class PermissionMatrixTest {

    @Test
    void onlyReceptionMayCreateAnEncounter() {
        assertThat(PermissionMatrix.grantingRole(ENCOUNTER_CREATE, List.of("RECEPTIONNISTE")))
                .contains("RECEPTIONNISTE");
        for (String role : List.of("MEDECIN", "PHARMACIEN", "PATIENT", "ANALYSTE_CERT")) {
            assertThat(PermissionMatrix.grantingRole(ENCOUNTER_CREATE, List.of(role))).as(role).isEmpty();
        }
        assertThat(PermissionMatrix.grantingRole(ENCOUNTER_CREATE, List.of())).isEmpty();
    }

    @Test
    void onlyADoctorWritesObservations() {
        for (String role : List.of("RECEPTIONNISTE", "MEDECIN", "PHARMACIEN", "PATIENT", "ANALYSTE_CERT")) {
            assertThat(PermissionMatrix.grantingRole(OBSERVATION_CREATE, List.of(role)).isPresent())
                    .as(role).isEqualTo(role.equals("MEDECIN"));
        }
    }

    @Test
    void onlyADoctorWritesReportsPrescriptionsAndAllergies() {
        for (var operation : List.of(COMPOSITION_CREATE, MEDICATION_REQUEST_CREATE, ALLERGY_CREATE)) {
            for (String role : List.of("RECEPTIONNISTE", "MEDECIN", "PHARMACIEN", "PATIENT", "ANALYSTE_CERT")) {
                assertThat(PermissionMatrix.grantingRole(operation, List.of(role)).isPresent())
                        .as(operation + " " + role).isEqualTo(role.equals("MEDECIN"));
            }
        }
    }

    @Test
    void readPermissionsFollowTheReferenceMatrix() {
        Map<PermissionMatrix.Operation, Set<String>> expected = Map.of(
                PATIENT_READ, Set.of("MEDECIN", "RECEPTIONNISTE", "PATIENT", "PHARMACIEN"),
                EVERYTHING_READ, Set.of("MEDECIN", "PATIENT"),
                ENCOUNTER_READ, Set.of("MEDECIN", "RECEPTIONNISTE", "PATIENT"),
                ALLERGY_READ, Set.of("MEDECIN", "PATIENT", "PHARMACIEN"),
                MEDICATION_REQUEST_READ, Set.of("MEDECIN", "PATIENT", "PHARMACIEN"),
                CLINICAL_READ, Set.of("MEDECIN", "PATIENT"),
                FILES_READ, Set.of("MEDECIN", "PATIENT"),
                AUDIT_READ, Set.of("ANALYSTE_CERT"));
        expected.forEach((operation, allowed) -> {
            for (String role : List.of("RECEPTIONNISTE", "MEDECIN", "PHARMACIEN", "PATIENT", "ANALYSTE_CERT")) {
                assertThat(PermissionMatrix.allows(operation, role))
                        .as(operation + " " + role).isEqualTo(allowed.contains(role));
            }
        });
    }

    @Test
    void permissionsAreTheUnionOfAllRoles() {
        assertThat(PermissionMatrix.grantingRole(ENCOUNTER_CREATE, List.of("MEDECIN", "RECEPTIONNISTE")))
                .contains("RECEPTIONNISTE");
    }

    @Test
    void receptionAssignsTheDoctorAndOnlyADoctorUpdates() {
        for (String role : List.of("RECEPTIONNISTE", "MEDECIN", "PHARMACIEN", "PATIENT", "ANALYSTE_CERT")) {
            assertThat(PermissionMatrix.grantingRole(ENCOUNTER_ASSIGN_DOCTOR, List.of(role)).isPresent())
                    .as(role).isEqualTo(role.equals("RECEPTIONNISTE"));
            assertThat(PermissionMatrix.grantingRole(ENCOUNTER_UPDATE, List.of(role)).isPresent())
                    .as(role).isEqualTo(role.equals("MEDECIN"));
        }
    }
}
