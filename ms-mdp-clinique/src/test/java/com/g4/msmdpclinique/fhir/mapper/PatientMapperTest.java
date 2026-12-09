package com.g4.msmdpclinique.fhir.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.web.dto.fhir.FhirPatient;
import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;

class PatientMapperTest {

    private final ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule());
    private final PatientMapper mapper = new PatientMapper();

    private Patient salma() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/seed/salma-patient.json")) {
            assertThat(in).isNotNull();
            return json.readValue(in, Patient.class);
        }
    }

    @Test
    void theMinimalPatientKeepsTheInsAndNothingToContactThePerson() throws Exception {
        FhirPatient fhir = mapper.toFhirMinimal(salma());

        assertThat(fhir.id()).isEqualTo("pat-001");
        assertThat(fhir.active()).isTrue();
        assertThat(fhir.identifier()).containsExactly(
                new FhirPatient.Identifier("official", "urn:ma:ins", "INS-0000000001"));
        assertThat(fhir.name().get(0).family()).isEqualTo("Alaoui");
        assertThat(fhir.name().get(0).given()).containsExactly("Salma");
        assertThat(fhir.gender()).isEqualTo("female");
        assertThat(fhir.birthDate()).isEqualTo("1990-05-14");
        assertThat(fhir.telecom()).isNull();
        assertThat(fhir.address()).isNull();
    }

    @Test
    void mapsSalmaSeedFixtureToFhirPatient() throws Exception {
        FhirPatient fhir = mapper.toFhir(salma());

        assertThat(fhir.resourceType()).isEqualTo("Patient");
        assertThat(fhir.id()).isEqualTo("pat-001");
        assertThat(fhir.active()).isTrue();
        assertThat(fhir.identifier()).containsExactly(
                new FhirPatient.Identifier("official", "urn:ma:ins", "INS-0000000001"),
                new FhirPatient.Identifier("secondary", "urn:ma:cin", "L123456"));
        assertThat(fhir.name()).hasSize(1);
        assertThat(fhir.name().get(0).family()).isEqualTo("Alaoui");
        assertThat(fhir.name().get(0).given()).containsExactly("Salma");
        assertThat(fhir.gender()).isEqualTo("female");
        assertThat(fhir.birthDate()).isEqualTo("1990-05-14");
        assertThat(fhir.telecom()).containsExactly(
                new FhirPatient.ContactPoint("phone", "+212600000000"),
                new FhirPatient.ContactPoint("email", "salma.alaoui@example.ma"));
        assertThat(fhir.address()).containsExactly(
                new FhirPatient.Address(java.util.List.of("12 rue des Orangers"), "Rabat"));
    }
}
