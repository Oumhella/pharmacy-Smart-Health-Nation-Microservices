package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.web.dto.fhir.FhirMedicationDispense;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MedicationDispenseMapperTest {

    private static final Instant HANDED_OVER = Instant.parse("2026-11-21T10:30:00Z");

    private final MedicationDispenseMapper mapper = new MedicationDispenseMapper();
    private final Consultation.Prescription prescribed = new Consultation.Prescription("pres-108",
            "Amlodipine 5 mg", "C08CA01", "1/jour", 30.0, "comprimé", 30, null, null, null, "active", List.of());

    @Test
    void reportsTheDispensedDrugAndItsIdentifier() {
        FhirMedicationDispense dispense = mapper.toFhir(dispensation("g2-0001", "Félodipine 5 mg", "C08CA02"),
                prescribed, "pat-001");

        assertThat(dispense.medicationCodeableConcept().text()).isEqualTo("Félodipine 5 mg");
        assertThat(dispense.medicationCodeableConcept().coding())
                .extracting(FhirTypes.Coding::code).containsExactly("C08CA02");
        assertThat(dispense.identifier())
                .extracting(FhirMedicationDispense.Identifier::value).containsExactly("g2-0001");
    }

    @Test
    void fallsBackToThePrescribedDrugWhenTheDispensationRecordsNone() {
        FhirMedicationDispense dispense = mapper.toFhir(dispensation(null, null, null), prescribed, "pat-001");

        assertThat(dispense.medicationCodeableConcept().text()).isEqualTo("Amlodipine 5 mg");
        assertThat(dispense.medicationCodeableConcept().coding())
                .extracting(FhirTypes.Coding::code).containsExactly("C08CA01");
        assertThat(dispense.identifier()).isNull();
    }

    @Test
    void neverCompletesTheDispensedDrugWithThePrescribedCode() {
        FhirMedicationDispense dispense = mapper.toFhir(dispensation("g2-0002", "Félodipine 5 mg", null),
                prescribed, "pat-001");

        assertThat(dispense.medicationCodeableConcept().text()).isEqualTo("Félodipine 5 mg");
        assertThat(dispense.medicationCodeableConcept().coding()).isNull();
    }

    private static Consultation.Dispensation dispensation(String identifier, String medicament, String atcCode) {
        return new Consultation.Dispensation("disp-pres108-01", identifier, null, null, HANDED_OVER, 30.0,
                medicament, atcCode, 30, "completed");
    }
}
