package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.web.BadRequestException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parsing shared by the write-side mappers. */
final class FhirValues {

    static final Pattern PATIENT_REFERENCE = Pattern.compile("Patient/([A-Za-z0-9.-]{1,64})");

    private FhirValues() {
    }

    /** The id part of a mandatory reference. */
    static String referencedId(String reference, Pattern pattern, String field, String expected) {
        Matcher matcher = reference == null ? null : pattern.matcher(reference);
        if (matcher == null || !matcher.matches()) {
            throw new BadRequestException("%s est obligatoire, au format %s.".formatted(field, expected));
        }
        return matcher.group(1);
    }

    static Instant instant(String value, String field) {
        try {
            // Millisecond precision, as MongoDB stores it.
            return OffsetDateTime.parse(value).toInstant().truncatedTo(ChronoUnit.MILLIS);
        } catch (DateTimeParseException e) {
            throw new BadRequestException(field + " doit être une date-heure ISO-8601 avec fuseau.");
        }
    }

    static LocalDate localDate(String value, String field) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new BadRequestException(field + " doit être une date AAAA-MM-JJ.");
        }
    }

    /** The single entry of a list of which only one is stored: a second one would be lost silently. */
    static <T> T only(List<T> values, String field) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        if (values.size() > 1) {
            throw new BadRequestException(field + " n'accepte qu'une seule entrée.");
        }
        return values.get(0);
    }

    static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
