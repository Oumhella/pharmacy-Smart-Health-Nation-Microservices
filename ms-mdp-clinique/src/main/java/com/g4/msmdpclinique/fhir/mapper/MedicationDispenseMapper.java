package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.web.dto.fhir.FhirMedicationDispense;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class MedicationDispenseMapper {

    public FhirMedicationDispense toFhir(Consultation.Dispensation dispensation,
                                         Consultation.Prescription parentPrescription,
                                         String patientId) {
        List<FhirMedicationDispense.Performer> performers =
                dispensation.pharmacie() != null && dispensation.pharmacie().id() != null
                        ? List.of(new FhirMedicationDispense.Performer(
                                FhirTypes.Reference.of("Organization/" + dispensation.pharmacie().id())))
                        : null;

        // What was handed over, which may differ from what was prescribed. The prescription's drug stands in only
        // for a dispensation that records none, and as a whole: a name and an ATC code of two drugs never mix.
        FhirTypes.CodeableConcept medication = medicationConcept(dispensation.atcCode(), dispensation.medicament());
        if (medication == null && parentPrescription != null) {
            medication = medicationConcept(parentPrescription.atcCode(), parentPrescription.medicament());
        }

        List<FhirMedicationDispense.Identifier> identifiers = dispensation.identifier() == null ? null
                : List.of(new FhirMedicationDispense.Identifier(dispensation.identifier()));

        String prescriptionId = parentPrescription == null ? null : parentPrescription.id();

        return new FhirMedicationDispense(
                "MedicationDispense",
                dispensation.id(),
                identifiers,
                dispensation.status(),
                medication,
                FhirMappingSupport.patientRef(patientId),
                prescriptionId == null ? null : List.of(FhirTypes.Reference.of("MedicationRequest/" + prescriptionId)),
                performers,
                FhirMappingSupport.formatInstant(dispensation.whenHandedOver()),
                dispensation.quantity() == null ? null : new FhirTypes.Quantity(dispensation.quantity(), null),
                dispensation.daysSupply() == null ? null
                        : new FhirTypes.Quantity(dispensation.daysSupply().doubleValue(), "jours"));
    }

    private static FhirTypes.CodeableConcept medicationConcept(String atcCode, String medicament) {
        if (atcCode == null && medicament == null) {
            return null;
        }
        if (atcCode == null) {
            return FhirTypes.CodeableConcept.of(null, null, medicament);
        }
        return new FhirTypes.CodeableConcept(
                List.of(new FhirTypes.Coding("http://www.whocc.no/atc", atcCode, null)),
                medicament);
    }
}
