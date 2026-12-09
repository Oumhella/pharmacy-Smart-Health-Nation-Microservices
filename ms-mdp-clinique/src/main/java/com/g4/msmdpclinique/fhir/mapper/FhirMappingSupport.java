package com.g4.msmdpclinique.fhir.mapper;

import com.g4.msmdpclinique.web.dto.fhir.FhirTypes;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Shared helpers for FHIR read-side mappers. */
final class FhirMappingSupport {

    private FhirMappingSupport() {
    }

    static String formatInstant(Instant instant) {
        return instant == null ? null : DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(instant.atOffset(ZoneOffset.UTC));
    }

    static String formatDate(LocalDate date) {
        return date == null ? null : date.toString();
    }

    static String compactId(String id) {
        return id == null ? "" : id.replace("-", "");
    }

    static FhirTypes.Reference patientRef(String patientId) {
        return patientId == null ? null : FhirTypes.Reference.of("Patient/" + patientId);
    }

    static FhirTypes.Reference encounterRef(String encounterId) {
        return encounterId == null ? null : FhirTypes.Reference.of("Encounter/" + encounterId);
    }

    /** The inverse of {@link #mimeTypeForFormat}: null for a type that is not an accepted attachment format. */
    static String formatForMimeType(String mimeType) {
        if (mimeType == null) {
            return null;
        }
        return switch (mimeType.split(";")[0].trim().toLowerCase()) {
            case "application/pdf" -> "pdf";
            case "application/dicom" -> "dicom";
            case "image/jpeg" -> "jpeg";
            case "image/png" -> "png";
            default -> null;
        };
    }

    static String mimeTypeForFormat(String format) {
        if (format == null) {
            return "application/octet-stream";
        }
        return switch (format.toLowerCase()) {
            case "pdf" -> "application/pdf";
            case "dicom" -> "application/dicom";
            case "jpeg", "jpg" -> "image/jpeg";
            case "png" -> "image/png";
            default -> "application/octet-stream";
        };
    }
}
