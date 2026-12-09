package com.g4.msmdpclinique.fhir.search;

import com.g4.msmdpclinique.web.BadRequestException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.List;

/** Translates FHIR date search parameters (e.g. {@code ge2026-11-01}, {@code le2026-12-01T23:59:59Z}). */
public record DateRangeFilter(Instant fromInclusive, Instant fromExclusive, Instant toInclusive, Instant toExclusive) {

    public static DateRangeFilter parse(List<String> params) {
        if (params == null || params.isEmpty()) {
            return new DateRangeFilter(null, null, null, null);
        }
        Instant ge = null;
        Instant gt = null;
        Instant le = null;
        Instant lt = null;
        for (String raw : params) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            if (raw.startsWith("ge")) {
                ge = parseInstant(raw.substring(2), false);
            } else if (raw.startsWith("gt")) {
                gt = parseInstant(raw.substring(2), true);
            } else if (raw.startsWith("le")) {
                le = parseInstant(raw.substring(2), true);
            } else if (raw.startsWith("lt")) {
                lt = parseInstant(raw.substring(2), false);
            } else {
                ge = parseInstant(raw, false);
                le = parseInstant(raw, true);
            }
        }
        return new DateRangeFilter(ge, gt, le, lt);
    }

    private static Instant parseInstant(String value, boolean endOfDayIfDateOnly) {
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException ignored) {
            try {
                LocalDate date = LocalDate.parse(value);
                return endOfDayIfDateOnly
                        ? date.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusNanos(1)
                        : date.atStartOfDay(ZoneOffset.UTC).toInstant();
            } catch (DateTimeParseException e) {
                throw new BadRequestException("Paramètre date invalide : " + value);
            }
        }
    }
}
