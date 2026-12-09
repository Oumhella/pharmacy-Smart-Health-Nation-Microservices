package com.g4.mscertificationdmia.storage;

/** What the caller must persist in the database: the key, the SHA-256 (hex) and the size. */
public record StoredObject(String storageKey, String sha256, long sizeBytes) {
}
