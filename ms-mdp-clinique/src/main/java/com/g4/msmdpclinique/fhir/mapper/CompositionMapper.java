package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.dto.fhir.FhirComposition;
import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.g4.msmdpclinique.fhir.mapper.FhirValues.PATIENT_REFERENCE;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.instant;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.isBlank;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.only;
import static com.g4.msmdpclinique.fhir.mapper.FhirValues.referencedId;

@Component
public class CompositionMapper {

    private static final Set<String> STATUSES = Set.of("preliminary", "final", "amended");
    private static final Pattern PRACTITIONER = Pattern.compile("Practitioner/(INPE\\d{9})");
    private static final Pattern ENCOUNTER = Pattern.compile("Encounter/([A-Za-z0-9.-]{1,64})");

    /** The derived id of a consultation's report (conventions.md §1). */
    public static String idOf(String consultationId) {
        return "comp-" + FhirMappingSupport.compactId(consultationId);
    }

    public String encounterId(FhirComposition composition) {
        return referencedId(composition.encounter() == null ? null : composition.encounter().reference(),
                ENCOUNTER, "encounter.reference", "Encounter/{id}");
    }

    public String patientId(FhirComposition composition) {
        return referencedId(composition.subject() == null ? null : composition.subject().reference(),
                PATIENT_REFERENCE, "subject.reference", "Patient/{id}");
    }

    /** {@code source} is not part of the DTO and stays empty. {@code date} defaults to now. */
    public Consultation.CompteRendu fromFhir(FhirComposition composition) {
        if (!"Composition".equals(composition.resourceType())) {
            throw new BadRequestException("resourceType doit valoir « Composition ».");
        }
        if (composition.status() == null || !STATUSES.contains(composition.status())) {
            throw new BadRequestException("status doit valoir preliminary, final ou amended.");
        }
        if (isBlank(composition.title())) {
            throw new BadRequestException("title est obligatoire.");
        }
        FhirTypes.Coding type = composition.type() == null || composition.type().coding() == null
                || composition.type().coding().isEmpty() ? null : composition.type().coding().get(0);
        if (type == null || isBlank(type.code())) {
            throw new BadRequestException("type.coding.code (LOINC) est obligatoire.");
        }
        FhirTypes.Reference author = only(composition.author(), "author");
        Matcher doctor = author == null || author.reference() == null ? null : PRACTITIONER.matcher(author.reference());
        if (doctor == null || !doctor.matches() || isBlank(author.display())) {
            throw new BadRequestException(
                    "author est obligatoire : reference Practitioner/INPE et 9 chiffres, et display (nom).");
        }
        if (composition.section() == null || composition.section().isEmpty()) {
            throw new BadRequestException("section est obligatoire.");
        }
        List<Consultation.Section> sections = composition.section().stream().map(CompositionMapper::section).toList();
        Instant validatedAt = composition.date() == null
                ? Instant.now().truncatedTo(ChronoUnit.MILLIS)
                : instant(composition.date(), "date");
        return new Consultation.CompteRendu(composition.title(), composition.status(), type.code(), sections,
                new Consultation.Validator(doctor.group(1), author.display()), validatedAt, null);
    }

    private static Consultation.Section section(FhirComposition.Section section) {
        if (section == null || isBlank(section.title()) || section.text() == null || isBlank(section.text().div())) {
            throw new BadRequestException("Chaque section exige title et text.div.");
        }
        FhirTypes.CodeableConcept code = section.code();
        String loinc = code == null || code.coding() == null || code.coding().isEmpty()
                ? null : code.coding().get(0).code();
        return new Consultation.Section(section.title(), loinc, section.text().div());
    }

    public Optional<FhirComposition> toFhir(Consultation consultation) {
        Consultation.CompteRendu cr = consultation.compteRendu();
        if (cr == null) {
            return Optional.empty();
        }
        List<FhirTypes.Reference> authors = cr.validatedBy() != null && cr.validatedBy().inpe() != null
                ? List.of(new FhirTypes.Reference("Practitioner/" + cr.validatedBy().inpe(), cr.validatedBy().nom()))
                : null;

        List<FhirComposition.Section> sections = cr.sections() == null ? List.of() :
                cr.sections().stream()
                        .map(s -> new FhirComposition.Section(
                                s.title(),
                                s.code() == null ? null : FhirTypes.CodeableConcept.ofCode(s.code()),
                                new FhirComposition.Narrative("generated", s.text())))
                        .toList();

        return Optional.of(new FhirComposition(
                "Composition",
                idOf(consultation.id()),
                cr.status(),
                cr.type() == null ? null : new FhirTypes.CodeableConcept(
                        List.of(new FhirTypes.Coding("http://loinc.org", cr.type(), null)), null),
                FhirMappingSupport.patientRef(consultation.patientId()),
                FhirMappingSupport.encounterRef(consultation.id()),
                FhirMappingSupport.formatInstant(cr.validatedAt()),
                authors,
                cr.title(),
                sections));
    }
}
