package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.web.dto.fhir.FhirProcedure;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class ProcedureMapper {

    public FhirProcedure toFhir(Consultation.Procedure procedure, String patientId, String encounterId) {
        FhirTypes.CodeableConcept code = procedure.code() == null
                ? FhirTypes.CodeableConcept.of(null, null, procedure.text())
                : new FhirTypes.CodeableConcept(
                        List.of(new FhirTypes.Coding("http://snomed.info/sct", procedure.code(), null)),
                        procedure.text());
        return new FhirProcedure(
                "Procedure",
                procedure.id(),
                "completed",
                code,
                FhirMappingSupport.patientRef(patientId),
                FhirMappingSupport.encounterRef(encounterId),
                FhirMappingSupport.formatInstant(procedure.date()),
                procedure.note() == null ? null : List.of(new FhirTypes.Annotation(procedure.note())));
    }
}
