package com.g4.mscertificationdmia.storage;

import java.util.UUID;

public final class StorageKeys {

    private StorageKeys() {}

    /** dossiers/{dossierId}/{documentId}-{fileName}, with a sanitized file name. */
    public static String document(UUID dossierId, UUID documentId, String originalFileName) {
        return "dossiers/%s/%s-%s".formatted(dossierId, documentId, sanitize(originalFileName));
    }

    /** test-sets/{testSetId}/data */
    public static String testSet(UUID testSetId) {
        return "test-sets/%s/data".formatted(testSetId);
    }

    /**
     * Keeps only the last path segment and [A-Za-z0-9._-]. The original name still goes in the
     * database column (for display); only the storage key uses the sanitized version.
     */
    static String sanitize(String name) {
        if (name == null) return "file";
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        base = base.replaceAll("[^A-Za-z0-9._-]", "_").replaceAll("^\\.+", "");
        if (base.length() > 120) base = base.substring(base.length() - 120);   // keeps the extension
        return base.isBlank() ? "file" : base;
    }
}
