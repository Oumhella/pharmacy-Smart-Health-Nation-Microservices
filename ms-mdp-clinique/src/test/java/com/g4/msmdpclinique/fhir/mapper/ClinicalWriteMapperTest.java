package com.g4.msmdpclinique.fhir.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.dto.fhir.FhirAllergyIntolerance;
import com.g4.msmdpclinique.web.dto.fhir.FhirComposition;
import com.g4.msmdpclinique.web.dto.fhir.FhirMedicationRequest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The write direction of the three clinical mappers. */
class ClinicalWriteMapperTest {

    private static final String REPORT = """
            {"resourceType":"Composition","status":"final","type":{"coding":[{"code":"11488-4"}]},
             "author":[{"reference":"Practitioner/INPE000000042","display":"Nadia Benali"}],
             "title":"CR","section":[{"title":"Motif","text":{"div":"Contrôle"}}]}
            """;
    private static final String PRESCRIPTION = """
            {"resourceType":"MedicationRequest","status":"active",
             "medicationCodeableConcept":{"text":"Paracétamol 1 g","coding":[{"system":"http://snomed.info/sct","code":"1"}]},
             "dosageInstruction":[{"text":"si besoin"}],
             "dispenseRequest":{"validityPeriod":{"start":"2026-12-05"},
               "expectedSupplyDuration":{"value":7,"unit":"d"}}}
            """;
    private static final String ALLERGY = """
            {"resourceType":"AllergyIntolerance","clinicalStatus":{"coding":[{"code":"active"}]},
             "criticality":"low","code":{"coding":[{"display":"Latex"}]}}
            """;

    private final ObjectMapper json = new ObjectMapper();
    private final CompositionMapper compositions = new CompositionMapper();
    private final MedicationRequestMapper prescriptions = new MedicationRequestMapper();
    private final AllergyIntoleranceMapper allergies = new AllergyIntoleranceMapper();

    @Test
    void aReportKeepsItsSectionsAndDatesItselfWhenUndated() throws Exception {
        Consultation.CompteRendu report = compositions.fromFhir(json.readValue(REPORT, FhirComposition.class));

        assertThat(report.sections()).containsExactly(new Consultation.Section("Motif", null, "Contrôle"));
        assertThat(report.type()).isEqualTo("11488-4");
        assertThat(report.validatedAt()).isNotNull();
    }

    @Test
    void aReportIsRefusedWhenIncomplete() {
        refused(REPORT.replace("\"final\"", "\"entered-in-error\""), FhirComposition.class);
        refused(REPORT.replace("INPE000000042", "42"), FhirComposition.class);
        refused(REPORT.replace("\"title\":\"CR\",", ""), FhirComposition.class);
        refused(REPORT.replace("\"div\":\"Contrôle\"", "\"div\":\" \""), FhirComposition.class);
    }

    @Test
    void onlyAnAtcCodingBecomesTheAtcCode() throws Exception {
        Consultation.Prescription prescription =
                prescriptions.fromFhir(json.readValue(PRESCRIPTION, FhirMedicationRequest.class));

        assertThat(prescription.atcCode()).isNull();
        assertThat(prescription.dureeTraitement()).isEqualTo(7);
        assertThat(prescription.dispensations()).isEmpty();
    }

    @Test
    void theTreatmentDurationIsReadInEitherSpellingAndAlwaysWrittenInJours() throws Exception {
        for (String unit : List.of("d", "jours")) {
            Consultation.Prescription prescription = prescriptions.fromFhir(json.readValue(
                    PRESCRIPTION.replace("\"unit\":\"d\"", "\"unit\":\"" + unit + "\""), FhirMedicationRequest.class));
            assertThat(prescription.dureeTraitement()).as(unit).isEqualTo(7);

            FhirMedicationRequest read = prescriptions.toFhir(prescription, "pat-001", "cons-001", null, null);
            assertThat(read.dispenseRequest().expectedSupplyDuration().value()).isEqualTo(7.0);
            assertThat(read.dispenseRequest().expectedSupplyDuration().unit()).isEqualTo("jours");
        }
    }

    @Test
    void aPrescriptionIsRefusedRatherThanSilentlyAltered() {
        // Another unit or a fraction would change the stored number of days.
        refused(PRESCRIPTION.replace("\"unit\":\"d\"", "\"unit\":\"wk\""), FhirMedicationRequest.class);
        refused(PRESCRIPTION.replace("\"value\":7", "\"value\":7.5"), FhirMedicationRequest.class);
        // A second instruction would be dropped.
        refused(PRESCRIPTION.replace("[{\"text\":\"si besoin\"}]", "[{\"text\":\"a\"},{\"text\":\"b\"}]"),
                FhirMedicationRequest.class);
        refused(PRESCRIPTION.replace("2026-12-05", "05/12/2026"), FhirMedicationRequest.class);
        refused(PRESCRIPTION.replace("{\"start\":\"2026-12-05\"}",
                "{\"start\":\"2026-12-05\",\"end\":\"2026-12-01\"}"), FhirMedicationRequest.class);
    }

    @Test
    void anAllergyTakesItsSubstanceFromTheCodingWhenThereIsNoText() throws Exception {
        Patient.Allergy allergy = allergies.fromFhir(json.readValue(ALLERGY, FhirAllergyIntolerance.class));

        assertThat(allergy.substance()).isEqualTo("Latex");
        assertThat(allergy.status()).isEqualTo("active");
        assertThat(allergy.manifestation()).isNull();
    }

    @Test
    void anAllergyIsRefusedWhenItsCodesAreUnknown() {
        refused(ALLERGY.replace("\"active\"", "\"gone\""), FhirAllergyIntolerance.class);
        refused(ALLERGY.replace("\"low\"", "\"medium\""), FhirAllergyIntolerance.class);
        refused(ALLERGY.replace("\"criticality\"", "\"reaction\":[{},{}],\"criticality\""),
                FhirAllergyIntolerance.class);
    }

    private void refused(String body, Class<?> type) {
        assertThatThrownBy(() -> {
            Object resource = json.readValue(body, type);
            if (resource instanceof FhirComposition composition) {
                compositions.fromFhir(composition);
            } else if (resource instanceof FhirMedicationRequest request) {
                prescriptions.fromFhir(request);
            } else {
                allergies.fromFhir((FhirAllergyIntolerance) resource);
            }
        }).as(body).isInstanceOf(BadRequestException.class);
    }
}
