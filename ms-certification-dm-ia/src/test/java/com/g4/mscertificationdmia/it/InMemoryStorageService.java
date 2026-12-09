package com.g4.mscertificationdmia.it;

import com.g4.mscertificationdmia.storage.StorageException;
import com.g4.mscertificationdmia.storage.StorageProperties;
import com.g4.mscertificationdmia.storage.StorageService;
import com.g4.mscertificationdmia.storage.StoredObject;
import io.minio.MinioClient;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Integration tests run without Docker: objects are kept in memory with the same SHA-256 contract as MinIO. */
public class InMemoryStorageService extends StorageService {

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();

    public InMemoryStorageService() {
        super(MinioClient.builder().endpoint("http://localhost:9").credentials("x", "y").build(),
                new StorageProperties("http://localhost:9", "x", "y", "docs", "sets"));
    }

    @Override
    public void ensureBuckets() {
        // nothing to create
    }

    @Override
    public StoredObject put(Bucket bucket, String key, InputStream content, long size, String contentType) {
        try (content) {
            byte[] bytes = content.readAllBytes();
            objects.put(bucket + "/" + key, bytes);
            return new StoredObject(key, sha256(bytes), bytes.length);
        } catch (IOException e) {
            throw new StorageException("Upload failed for " + key, e);
        }
    }

    @Override
    public InputStream openVerified(Bucket bucket, String key, String expectedSha256) {
        byte[] bytes = bytes(bucket, key);
        if (!sha256(bytes).equalsIgnoreCase(expectedSha256)) {
            throw new StorageException("Stored object failed its integrity check");
        }
        return new ByteArrayInputStream(bytes);
    }

    @Override
    public InputStream open(Bucket bucket, String key) {
        return new ByteArrayInputStream(bytes(bucket, key));
    }

    @Override
    public void delete(Bucket bucket, String key) {
        objects.remove(bucket + "/" + key);
    }

    private byte[] bytes(Bucket bucket, String key) {
        byte[] bytes = objects.get(bucket + "/" + key);
        if (bytes == null) throw new StorageException("Cannot read " + key);
        return bytes;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
