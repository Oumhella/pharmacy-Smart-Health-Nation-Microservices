package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/** Upload rules of spec 6.2 and 10.4. Files are never opened, parsed or executed by S2. */
final class UploadPolicy {

    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "pdf", "application/pdf",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "csv", "text/csv",
            "zip", "application/zip",
            "json", "application/json");

    private static final Map<String, String> TEST_SET_CONTENT_TYPES = Map.of(
            "csv", "text/csv",
            "zip", "application/zip",
            "json", "application/json");

    private static final int SNIFF_BYTES = 8192;

    private UploadPolicy() {}

    /** Display name: last path segment, control characters removed, at most 255 characters. */
    static String cleanFileName(String original) {
        String name = original == null ? "" : original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("\\p{Cntrl}", "").trim();
        if (name.length() > 255) name = name.substring(name.length() - 255);   // keeps the extension
        return name.isBlank() ? "file" : name;
    }

    /** Returns the canonical content type. 400 empty, 413 too large, 415 type not allowed or content mismatch. */
    static String validate(MultipartFile file, String fileName, long maxBytes) {
        return validateWithTypes(file, fileName, maxBytes, CONTENT_TYPES,
                "Allowed file types: PDF, DOCX, CSV, ZIP, JSON.");
    }

    /** Sealed test sets only accept dataset formats (CSV, ZIP, JSON). */
    static String validateTestSet(MultipartFile file, String fileName, long maxBytes) {
        return validateWithTypes(file, fileName, maxBytes, TEST_SET_CONTENT_TYPES,
                "Allowed test set file types: CSV, ZIP, JSON.");
    }

    private static String validateWithTypes(MultipartFile file, String fileName, long maxBytes,
                                           Map<String, String> allowedTypes, String allowedMessage) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "The file is empty.");
        }
        if (file.getSize() > maxBytes) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE",
                    "The file exceeds the upload limit of " + (maxBytes / (1024 * 1024)) + " MB.");
        }
        int dot = fileName.lastIndexOf('.');
        String extension = dot < 0 ? "" : fileName.substring(dot + 1).toLowerCase(Locale.ROOT);
        String contentType = allowedTypes.get(extension);
        if (contentType == null) {
            throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "FILE_TYPE_NOT_ALLOWED", allowedMessage);
        }
        if (!contentMatches(extension, readHead(file))) {
            throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "FILE_TYPE_NOT_ALLOWED",
                    "The file content does not match its extension.");
        }
        return contentType;
    }

    private static byte[] readHead(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(SNIFF_BYTES);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "The file cannot be read.");
        }
    }

    private static boolean contentMatches(String extension, byte[] head) {
        return switch (extension) {
            case "pdf" -> new String(head, 0, Math.min(head.length, 1024), StandardCharsets.ISO_8859_1)
                    .contains("%PDF-");
            case "docx", "zip" -> head.length >= 4 && head[0] == 'P' && head[1] == 'K'
                    && head[2] == 3 && head[3] == 4;
            case "json" -> hasNoNul(head) && startsLikeJson(head);
            case "csv" -> hasNoNul(head);
            default -> false;
        };
    }

    private static boolean hasNoNul(byte[] head) {
        for (byte b : head) if (b == 0) return false;
        return true;
    }

    private static boolean startsLikeJson(byte[] head) {
        int i = 0;
        if (head.length >= 3 && (head[0] & 0xFF) == 0xEF && (head[1] & 0xFF) == 0xBB && (head[2] & 0xFF) == 0xBF) {
            i = 3;                                          // UTF-8 byte order mark
        }
        while (i < head.length && (head[i] == ' ' || head[i] == '\t' || head[i] == '\r' || head[i] == '\n')) i++;
        return i < head.length && (head[i] == '{' || head[i] == '[');
    }
}
