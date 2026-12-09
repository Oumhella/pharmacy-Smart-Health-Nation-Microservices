package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.web.dto.fhir.FhirPatient;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Maps internal {@link Patient} documents to FHIR R4 {@link FhirPatient}. */
@Component
public class PatientMapper {

    public FhirPatient toFhir(Patient patient) {
        if (patient == null) {
            throw new IllegalArgumentException("patient ne peut pas être null");
        }

        List<FhirPatient.Identifier> identifiers = new ArrayList<>();
        if (hasText(patient.ins())) {
            identifiers.add(new FhirPatient.Identifier("official", "urn:ma:ins", patient.ins()));
        }
        if (hasText(patient.cin())) {
            identifiers.add(new FhirPatient.Identifier("secondary", "urn:ma:cin", patient.cin()));
        }

        List<FhirPatient.HumanName> names = List.of(new FhirPatient.HumanName(
                patient.nom(),
                hasText(patient.prenom()) ? List.of(patient.prenom()) : null));

        List<FhirPatient.ContactPoint> telecoms = new ArrayList<>();
        if (hasText(patient.phoneNumber())) {
            telecoms.add(new FhirPatient.ContactPoint("phone", patient.phoneNumber()));
        }
        if (hasText(patient.email())) {
            telecoms.add(new FhirPatient.ContactPoint("email", patient.email()));
        }

        List<FhirPatient.Address> addresses = (hasText(patient.address()) || hasText(patient.ville()))
                ? List.of(new FhirPatient.Address(
                        hasText(patient.address()) ? List.of(patient.address()) : null,
                        patient.ville()))
                : null;

        return new FhirPatient(
                "Patient",
                patient.id(),
                identifiers.isEmpty() ? null : identifiers,
                patient.active(),
                names,
                telecoms.isEmpty() ? null : telecoms,
                mapGender(patient.gender()),
                patient.birthDate() != null ? patient.birthDate().toString() : null,
                addresses);
    }

    /** What a pharmacist needs to identify the person (DPI_Reference.md §4.3): no CIN, contact or address. */
    public FhirPatient toFhirMinimal(Patient patient) {
        FhirPatient full = toFhir(patient);
        List<FhirPatient.Identifier> ins = hasText(patient.ins())
                ? List.of(new FhirPatient.Identifier("official", "urn:ma:ins", patient.ins()))
                : null;
        return new FhirPatient("Patient", full.id(), ins, full.active(), full.name(), null, full.gender(),
                full.birthDate(), null);
    }

    private static String mapGender(String gender) {
        if (gender == null) {
            return "unknown";
        }
        return switch (gender.trim().toUpperCase()) {
            case "F", "FEMALE" -> "female";
            case "M", "MALE" -> "male";
            default -> "unknown";
        };
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
