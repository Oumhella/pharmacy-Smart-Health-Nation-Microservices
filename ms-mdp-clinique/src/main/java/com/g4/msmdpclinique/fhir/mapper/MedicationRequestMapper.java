package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.dto.fhir.FhirMedicationRequest;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import static com.g4.msmdpclinique.fhir.mapper.FhirValues.PATIENT_REFERENCE;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.isBlank;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.localDate;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.only;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.referencedId;

@Component
public class MedicationRequestMapper {

    private static final String ATC_SYSTEM = "http://www.whocc.no/atc";
    private static final Set<String> STATUSES = Set.of("active", "completed", "stopped", "cancelled");
    private static final Set<String> DAY_UNITS = Set.of("d", "day", "days", "jour", "jours");
    private static final Pattern PRACTITIONER = Pattern.compile("Practitioner/(INPE\\d{9})");
    private static final Pattern ENCOUNTER = Pattern.compile("Encounter/([A-Za-z0-9.-]{1,64})");

    public String encounterId(FhirMedicationRequest request) {
        return referencedId(request.encounter() == null ? null : request.encounter().reference(),
                ENCOUNTER, "encounter.reference", "Encounter/{id}");
    }

    public String patientId(FhirMedicationRequest request) {
        return referencedId(request.subject() == null ? null : request.subject().reference(),
                PATIENT_REFERENCE, "subject.reference", "Patient/{id}");
    }

    /** The prescriber's INPE, or null when the request names none. */
    public String requesterInpe(FhirMedicationRequest request) {
        if (request.requester() == null) {
            return null;
        }
        return referencedId(request.requester().reference(), PRACTITIONER, "requester.reference",
                "Practitioner/INPE et 9 chiffres");
    }

    /** The result has no id yet and no dispensation. */
    public Consultation.Prescription fromFhir(FhirMedicationRequest request) {
        if (!"MedicationRequest".equals(request.resourceType())) {
            throw new BadRequestException("resourceType doit valoir « MedicationRequest ».");
        }
        if (request.status() == null || !STATUSES.contains(request.status())) {
            throw new BadRequestException("status doit valoir active, completed, stopped ou cancelled.");
        }
        if (request.intent() != null && !"order".equals(request.intent())) {
            throw new BadRequestException("intent doit être absent ou valoir order.");
        }
        FhirTypes.CodeableConcept concept = request.medicationCodeableConcept();
        List<FhirTypes.Coding> codings = concept == null || concept.coding() == null ? List.of() : concept.coding();
        String medication = concept == null ? null : concept.text();
        if (isBlank(medication) && !codings.isEmpty()) {
            medication = codings.get(0).display();
        }
        if (isBlank(medication)) {
            throw new BadRequestException("medicationCodeableConcept.text est obligatoire.");
        }
        // Only an ATC coding is an ATC code; another terminology is not stored under that name.
        String atcCode = codings.stream()
                .filter(coding -> coding.system() == null || ATC_SYSTEM.equals(coding.system()))
                .map(FhirTypes.Coding::code)
                .filter(code -> !isBlank(code))
                .findFirst().orElse(null);
        FhirMedicationRequest.Dosage dosage = only(request.dosageInstruction(), "dosageInstruction");
        if (dosage == null || isBlank(dosage.text())) {
            throw new BadRequestException("dosageInstruction.text (posologie) est obligatoire.");
        }

        FhirMedicationRequest.DispenseRequest dispense = request.dispenseRequest();
        FhirMedicationRequest.ValidityPeriod validity = dispense == null ? null : dispense.validityPeriod();
        if (validity == null || validity.start() == null) {
            throw new BadRequestException("dispenseRequest.validityPeriod.start est obligatoire.");
        }
        LocalDate start = localDate(validity.start(), "dispenseRequest.validityPeriod.start");
        LocalDate end = validity.end() == null
                ? null : localDate(validity.end(), "dispenseRequest.validityPeriod.end");
        if (end != null && end.isBefore(start)) {
            throw new BadRequestException("La fin de validité ne peut pas précéder son début.");
        }
        FhirTypes.Quantity quantity = dispense.quantity();
        if (quantity != null && !positive(quantity.value())) {
            throw new BadRequestException("dispenseRequest.quantity.value doit être un nombre positif.");
        }
        Integer repeats = dispense.numberOfRepeatsAllowed();
        if (repeats != null && repeats < 0) {
            throw new BadRequestException("dispenseRequest.numberOfRepeatsAllowed ne peut pas être négatif.");
        }
        return new Consultation.Prescription(null, medication, atcCode, dosage.text(),
                quantity == null ? null : quantity.value(), quantity == null ? null : quantity.unit(),
                days(dispense.expectedSupplyDuration()), repeats, start, end, request.status(), List.of());
    }

    /** Stored as a number of days, so another unit would silently change the duration. Both « jours » and « d » are read. */
    private static Integer days(FhirTypes.Quantity duration) {
        if (duration == null) {
            return null;
        }
        Double value = duration.value();
        if (!positive(value) || value != Math.rint(value) || value > Integer.MAX_VALUE
                || duration.unit() != null && !DAY_UNITS.contains(duration.unit())) {
            throw new BadRequestException(
                    "dispenseRequest.expectedSupplyDuration doit être un nombre entier de jours (unité « jours » ou « d »).");
        }
        return value.intValue();
    }

    private static boolean positive(Double value) {
        return value != null && Double.isFinite(value) && value > 0;
    }

    /** The same projection as the read side: authored at the visit start, by the consultation's doctor. */
    public FhirMedicationRequest toFhir(Consultation.Prescription prescription, Consultation consultation) {
        return toFhir(prescription, consultation.patientId(), consultation.id(),
                FhirMappingSupport.formatInstant(consultation.startDate()),
                consultation.doctor() == null ? null : consultation.doctor().inpe());
    }

    public FhirMedicationRequest toFhir(Consultation.Prescription prescription, String patientId,
                                        String encounterId, String authoredOn, String doctorInpe) {
        FhirMedicationRequest.ValidityPeriod validity =
                (prescription.validityStart() != null || prescription.validityEnd() != null)
                        ? new FhirMedicationRequest.ValidityPeriod(
                                FhirMappingSupport.formatDate(prescription.validityStart()),
                                FhirMappingSupport.formatDate(prescription.validityEnd()))
                        : null;

        FhirTypes.Quantity qty = prescription.quantite() != null
                ? new FhirTypes.Quantity(prescription.quantite(), prescription.unite())
                : null;

        // Days, written "jours" as in topic-a-fhir-bundle.md and the MedicationDispense daysSupply.
        FhirTypes.Quantity expectedSupplyDuration = prescription.dureeTraitement() == null
                ? null
                : new FhirTypes.Quantity(prescription.dureeTraitement().doubleValue(), "jours");

        FhirMedicationRequest.DispenseRequest dispenseRequest =
                (validity != null || prescription.repeats() != null || qty != null || expectedSupplyDuration != null)
                        ? new FhirMedicationRequest.DispenseRequest(validity, prescription.repeats(), qty, expectedSupplyDuration)
                        : null;

        FhirTypes.CodeableConcept medication = prescription.atcCode() == null
                ? FhirTypes.CodeableConcept.of(null, null, prescription.medicament())
                : new FhirTypes.CodeableConcept(
                        List.of(new FhirTypes.Coding("http://www.whocc.no/atc", prescription.atcCode(), null)),
                        prescription.medicament());

        return new FhirMedicationRequest(
                "MedicationRequest",
                prescription.id(),
                prescription.status(),
                "order",
                medication,
                FhirMappingSupport.patientRef(patientId),
                FhirMappingSupport.encounterRef(encounterId),
                authoredOn,
                doctorInpe == null ? null : FhirTypes.Reference.of("Practitioner/" + doctorInpe),
                prescription.posologie() == null ? null : List.of(new FhirMedicationRequest.Dosage(prescription.posologie())),
                dispenseRequest);
    }
}
