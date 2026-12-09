package com.g4.mscertificationdmia.storage;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * The only class that talks to MinIO. Buckets are private and nothing is exposed through signed
 * URLs: S2 streams the bytes after an authorization check made by the caller.
 *
 * The TEST_SETS bucket must only be used by the test-set service and the evaluation runner.
 * No controller may stream from it (spec 5.3 rule 7, 10.3).
 */
@Service
public class StorageService {

    public enum Bucket { DOCUMENTS, TEST_SETS }

    private static final Logger log = LoggerFactory.getLogger(StorageService.class);

    private final MinioClient client;
    private final StorageProperties props;

    public StorageService(MinioClient client, StorageProperties props) {
        this.client = client;
        this.props = props;
    }

    /** Non-fatal at startup: if MinIO is not up yet, the health probe retries later. */
    @EventListener(ApplicationReadyEvent.class)
    void initAtStartup() {
        try {
            ensureBuckets();
        } catch (Exception e) {
            log.warn("Object storage not reachable at startup; readiness stays DOWN until it is. ({})",
                    e.getMessage());
        }
    }

    /** Idempotent: creates a missing bucket, fails if MinIO is unreachable. */
    public void ensureBuckets() {
        try {
            for (String name : List.of(props.documentsBucket(), props.testSetsBucket())) {
                if (!client.bucketExists(BucketExistsArgs.builder().bucket(name).build())) {
                    client.makeBucket(MakeBucketArgs.builder().bucket(name).build());
                    log.info("Created bucket {}", name);
                }
            }
        } catch (Exception e) {
            throw new StorageException("Object storage unreachable", e);
        }
    }

    /**
     * Streams the content to MinIO and returns its SHA-256 computed on the fly.
     * The size must be known (MultipartFile.getSize()). Closes the input stream.
     */
    public StoredObject put(Bucket bucket, String key, InputStream content, long size, String contentType) {
        if (size < 0) throw new IllegalArgumentException("size must be known");
        MessageDigest digest = newDigest();
        try (DigestInputStream in = new DigestInputStream(content, digest)) {
            client.putObject(PutObjectArgs.builder()
                    .bucket(bucketName(bucket))
                    .object(key)
                    .stream(in, size, -1)
                    .contentType(contentType == null ? "application/octet-stream" : contentType)
                    .build());
        } catch (Exception e) {
            throw new StorageException("Upload failed for " + key, e);
        }
        return new StoredObject(key, HexFormat.of().formatHex(digest.digest()), size);
    }

    /**
     * Returns a stream of the object after checking its SHA-256 against the stored value
     * (two passes: nothing is sent if the object was altered). The caller must close the stream.
     */
    public InputStream openVerified(Bucket bucket, String key, String expectedSha256) {
        String actual = computeSha256(bucket, key);
        if (!java.security.MessageDigest.isEqual(
                actual.getBytes(), expectedSha256.toLowerCase().getBytes())) {
            log.error("Integrity check failed for {} in bucket {}", key, bucketName(bucket));
            throw new StorageException("Stored object failed its integrity check");
        }
        return open(bucket, key);
    }

    /**
     * Raw stream, for the evaluation runner that has already checked the test set's hash.
     * Prefer openVerified for anything that leaves the service.
     */
    public InputStream open(Bucket bucket, String key) {
        try {
            return client.getObject(GetObjectArgs.builder().bucket(bucketName(bucket)).object(key).build());
        } catch (Exception e) {
            throw new StorageException("Cannot read " + key, e);
        }
    }

    /** Idempotent: deleting a missing object is not an error. */
    public void delete(Bucket bucket, String key) {
        try {
            client.removeObject(RemoveObjectArgs.builder().bucket(bucketName(bucket)).object(key).build());
        } catch (Exception e) {
            throw new StorageException("Cannot delete " + key, e);
        }
    }

    private String computeSha256(Bucket bucket, String key) {
        MessageDigest digest = newDigest();
        try (DigestInputStream in = new DigestInputStream(open(bucket, key), digest)) {
            in.transferTo(OutputStream.nullOutputStream());
        } catch (IOException e) {
            throw new StorageException("Cannot read " + key, e);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private String bucketName(Bucket bucket) {
        return bucket == Bucket.DOCUMENTS ? props.documentsBucket() : props.testSetsBucket();
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
