package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.dto.fhir.FhirAllergyIntolerance;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

import static com.g4.msmdpclinique.fhir.mapper.FhirValues.PATIENT_REFERENCE;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.isBlank;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.localDate;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.only;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.referencedId;

@Component
public class AllergyIntoleranceMapper {

    private static final Set<String> STATUSES = Set.of("active", "inactive", "resolved");
    private static final Set<String> TYPES = Set.of("allergy", "intolerance");
    private static final Set<String> CRITICALITIES = Set.of("low", "high", "unable-to-assess");
    private static final Set<String> SEVERITIES = Set.of("mild", "moderate", "severe");

    public String patientId(FhirAllergyIntolerance allergy) {
        return referencedId(allergy.patient() == null ? null : allergy.patient().reference(),
                PATIENT_REFERENCE, "patient.reference", "Patient/{id}");
    }

    /** The result has no id yet: it depends on the entries already stored on the patient. */
    public Patient.Allergy fromFhir(FhirAllergyIntolerance allergy) {
        if (!"AllergyIntolerance".equals(allergy.resourceType())) {
            throw new BadRequestException("resourceType doit valoir « AllergyIntolerance ».");
        }
        FhirTypes.Coding status = firstCoding(allergy.clinicalStatus());
        if (status == null || status.code() == null || !STATUSES.contains(status.code())) {
            throw new BadRequestException("clinicalStatus.coding.code doit valoir active, inactive ou resolved.");
        }
        if (allergy.type() != null && !TYPES.contains(allergy.type())) {
            throw new BadRequestException("type doit valoir allergy ou intolerance.");
        }
        if (allergy.criticality() == null || !CRITICALITIES.contains(allergy.criticality())) {
            throw new BadRequestException("criticality doit valoir low, high ou unable-to-assess.");
        }
        String substance = text(allergy.code());
        if (isBlank(substance)) {
            throw new BadRequestException("code.text (substance) est obligatoire.");
        }
        FhirAllergyIntolerance.Reaction reaction = only(allergy.reaction(), "reaction");
        String manifestation = reaction == null ? null
                : text(only(reaction.manifestation(), "reaction.manifestation"));
        String severity = reaction == null ? null : reaction.severity();
        if (severity != null && !SEVERITIES.contains(severity)) {
            throw new BadRequestException("reaction.severity doit valoir mild, moderate ou severe.");
        }
        return new Patient.Allergy(null, substance, allergy.type(), allergy.criticality(), status.code(),
                manifestation, severity,
                allergy.recordedDate() == null ? null : localDate(allergy.recordedDate(), "recordedDate"));
    }

    /** The free text, else the display of the first coding. */
    private static String text(FhirTypes.CodeableConcept concept) {
        if (concept == null) {
            return null;
        }
        FhirTypes.Coding coding = firstCoding(concept);
        return !isBlank(concept.text()) || coding == null ? concept.text() : coding.display();
    }

    private static FhirTypes.Coding firstCoding(FhirTypes.CodeableConcept concept) {
        return concept == null || concept.coding() == null || concept.coding().isEmpty()
                ? null : concept.coding().get(0);
    }

    public FhirAllergyIntolerance toFhir(Patient.Allergy allergy, String patientId) {
        List<FhirAllergyIntolerance.Reaction> reactions =
                (allergy.manifestation() != null || allergy.severity() != null)
                        ? List.of(new FhirAllergyIntolerance.Reaction(
                                allergy.manifestation() == null
                                        ? null
                                        : List.of(FhirTypes.CodeableConcept.of(null, null, allergy.manifestation())),
                                allergy.severity()))
                        : null;

        return new FhirAllergyIntolerance(
                "AllergyIntolerance",
                allergy.id(),
                allergy.status() == null ? null : FhirTypes.CodeableConcept.ofCode(allergy.status()),
                allergy.type(),
                allergy.criticality(),
                FhirTypes.CodeableConcept.of(null, null, allergy.substance()),
                FhirMappingSupport.patientRef(patientId),
                FhirMappingSupport.formatDate(allergy.recordedDate()),
                reactions);
    }
}
