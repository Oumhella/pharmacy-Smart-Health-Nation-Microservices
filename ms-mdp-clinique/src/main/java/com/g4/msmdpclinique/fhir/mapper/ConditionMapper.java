package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.web.dto.fhir.FhirCondition;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ConditionMapper {

    public FhirCondition toFhir(Patient.PatientCondition condition, String patientId) {
        return new FhirCondition(
                "Condition",
                condition.id(),
                List.of(FhirTypes.CodeableConcept.ofCode("problem-list-item")),
                condition.status() == null ? null : FhirTypes.CodeableConcept.ofCode(condition.status()),
                codeConcept(condition.code(), condition.text()),
                FhirMappingSupport.patientRef(patientId),
                null,
                FhirMappingSupport.formatDate(condition.onsetDate()));
    }

    public FhirCondition toFhirDiagnosis(Consultation.Diagnosis diagnosis, String patientId,
                                         String consultationId, int index) {
        // TODO: use diagnosis.id() once Consultation.Diagnosis adds the stored dx- id field
        String id = "dx-" + FhirMappingSupport.compactId(consultationId) + "-" + String.format("%02d", index);
        return new FhirCondition(
                "Condition",
                id,
                List.of(FhirTypes.CodeableConcept.ofCode("encounter-diagnosis")),
                FhirTypes.CodeableConcept.ofCode("active"),
                codeConcept(diagnosis.code(), diagnosis.text()),
                FhirMappingSupport.patientRef(patientId),
                FhirMappingSupport.encounterRef(consultationId),
                null);
    }

    private static FhirTypes.CodeableConcept codeConcept(String code, String text) {
        if (code == null) {
            return FhirTypes.CodeableConcept.of(null, null, text);
        }
        String system = code.chars().allMatch(Character::isDigit)
                ? "http://snomed.info/sct"
                : "http://hl7.org/fhir/sid/icd-10";
        return new FhirTypes.CodeableConcept(List.of(new FhirTypes.Coding(system, code, null)), text);
    }
}
