package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.domain.TestSet;
import com.g4.mscertificationdmia.persistence.TestSetRepository;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.storage.StorageException;
import com.g4.mscertificationdmia.storage.StorageKeys;
import com.g4.mscertificationdmia.storage.StorageService;
import com.g4.mscertificationdmia.storage.StorageService.Bucket;
import com.g4.mscertificationdmia.storage.StoredObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TestSetService {

    private static final Logger log = LoggerFactory.getLogger(TestSetService.class);

    private final TestSetRepository testSets;
    private final StorageService storage;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final long maxBytes;

    public TestSetService(TestSetRepository testSets, StorageService storage, AuditService audit,
                          TransactionTemplate tx,
                          @Value("${s2.documents.max-upload-mb:50}") int maxUploadMb) {
        this.testSets = testSets;
        this.storage = storage;
        this.audit = audit;
        this.tx = tx;
        this.maxBytes = maxUploadMb * 1024L * 1024L;
    }

    /**
     * Uploads a sealed test set into the private TEST_SETS bucket and stores its metadata.
     * Content is never exposed by any endpoint (spec 5.3 rule 7, 10.3).
     */
    public TestSet upload(String name, String description, String taskType, int recordCount,
                          List<String> subgroupAttributes, MultipartFile file, CurrentUser user) {
        String cleanName = requireText(name, "name", 200);
        String cleanTaskType = requireText(taskType, "taskType", 40);
        String cleanDescription = description == null || description.isBlank() ? null : description.trim();
        if (recordCount <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    "recordCount must be positive.");
        }
        List<String> cleanSubgroups = sanitizeSubgroups(subgroupAttributes);

        String fileName = UploadPolicy.cleanFileName(file == null ? null : file.getOriginalFilename());
        String contentType = UploadPolicy.validateTestSet(file, fileName, maxBytes);

        UUID testSetId = UUID.randomUUID();
        String key = StorageKeys.testSet(testSetId);
        StoredObject stored;
        try (InputStream in = file.getInputStream()) {
            stored = storage.put(Bucket.TEST_SETS, key, in, file.getSize(), contentType);
        } catch (IOException e) {
            throw new StorageException("Cannot read the uploaded test set", e);
        }

        try {
            return tx.execute(s -> {
                TestSet saved = testSets.save(TestSet.create(
                        testSetId, cleanName, cleanDescription, cleanTaskType,
                        recordCount, cleanSubgroups, stored, user.uid()));
                audit.record(AuditAction.TEST_SET_UPLOADED, "TEST_SET", testSetId, Map.of(
                        "name", cleanName,
                        "taskType", cleanTaskType,
                        "recordCount", recordCount,
                        "sha256", stored.sha256()));
                return saved;
            });
        } catch (RuntimeException e) {
            removeQuietly(key);
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public List<TestSet> list(boolean activeOnly) {
        return activeOnly
                ? testSets.findByRetiredAtIsNullOrderByCreatedAtDesc()
                : testSets.findAllByOrderByCreatedAtDesc();
    }

    @Transactional
    public TestSet retire(UUID id) {
        TestSet testSet = testSets.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found."));
        if (testSet.retire()) {
            audit.record(AuditAction.TEST_SET_RETIRED, "TEST_SET", testSet.getId(),
                    Map.of("name", testSet.getName()));
        }
        return testSet;
    }

    private static String requireText(String value, String field, int maxLen) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", field + " is required.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLen) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    field + " must not exceed " + maxLen + " characters.");
        }
        return trimmed;
    }

    private static List<String> sanitizeSubgroups(List<String> raw) {
        if (raw == null || raw.isEmpty()) return List.of();
        return raw.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
    }

    private void removeQuietly(String key) {
        try {
            storage.delete(Bucket.TEST_SETS, key);
        } catch (RuntimeException e) {
            log.warn("Could not remove test set object {} from storage; it stays as an orphan", key);
        }
    }
}
