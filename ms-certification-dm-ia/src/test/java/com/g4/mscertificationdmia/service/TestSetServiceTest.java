package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.domain.TestSet;
import com.g4.mscertificationdmia.persistence.TestSetRepository;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.security.Roles;
import com.g4.mscertificationdmia.storage.StorageService;
import com.g4.mscertificationdmia.storage.StorageService.Bucket;
import com.g4.mscertificationdmia.storage.StoredObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TestSetServiceTest {

    @Mock private TestSetRepository testSets;
    @Mock private StorageService storage;
    @Mock private AuditService audit;
    @Mock private TransactionTemplate tx;

    private TestSetService service;
    private final CurrentUser agent = new CurrentUser("agent-1", Set.of(Roles.AGENT_AGENCE));

    @BeforeEach
    void setUp() {
        lenient().when(tx.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(TransactionStatus.class));
        });
        service = new TestSetService(testSets, storage, audit, tx, 1);
    }

    @Test
    void uploadStoresInSealedBucketAndRecordsAudit() {
        var csv = new MockMultipartFile(
                "file", "ts.csv", "text/csv", "id,label\n1,positive\n".getBytes(StandardCharsets.UTF_8));
        when(storage.put(eq(Bucket.TEST_SETS), any(), any(), eq((long) csv.getSize()), eq("text/csv")))
                .thenAnswer(inv -> new StoredObject(inv.getArgument(1), "abc123", csv.getSize()));
        when(testSets.save(any(TestSet.class))).thenAnswer(inv -> inv.getArgument(0));

        TestSet saved = service.upload("TS-2026-03", " Chest X-Ray benchmark ", "classification",
                2400, List.of("sex", "age_band", "sex"), csv, agent);

        assertThat(saved.getName()).isEqualTo("TS-2026-03");
        assertThat(saved.getDescription()).isEqualTo("Chest X-Ray benchmark");
        assertThat(saved.getTaskType()).isEqualTo("classification");
        assertThat(saved.getRecordCount()).isEqualTo(2400);
        assertThat(saved.getSubgroupAttributes()).containsExactly("sex", "age_band");
        assertThat(saved.getStorageKey()).isEqualTo("test-sets/" + saved.getId() + "/data");
        assertThat(saved.getSha256()).isEqualTo("abc123");
        assertThat(saved.isRetired()).isFalse();

        verify(audit).record(eq(AuditAction.TEST_SET_UPLOADED), eq("TEST_SET"), eq(saved.getId()), any());
    }

    @Test
    void uploadRejectsDisallowedTypeOrOversizeOrBadMetadata() {
        var pdf = new MockMultipartFile(
                "file", "doc.pdf", "application/pdf", "%PDF-1.4\n".getBytes(StandardCharsets.ISO_8859_1));
        assertThatThrownBy(() -> service.upload("TS-1", null, "classification", 10, null, pdf, agent))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE));

        var tooBig = new MockMultipartFile("file", "big.csv", "text/csv", new byte[2 * 1024 * 1024]);
        assertThatThrownBy(() -> service.upload("TS-1", null, "classification", 10, null, tooBig, agent))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE));

        var csv = new MockMultipartFile(
                "file", "ts.csv", "text/csv", "a,b\n1,2\n".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> service.upload("TS-1", null, "classification", 0, null, csv, agent))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));

        verify(storage, never()).put(any(), any(), any(), anyLong(), any());
    }

    @Test
    void uploadCleansUpMinioObjectWhenDatabaseSaveFails() {
        var json = new MockMultipartFile(
                "file", "ts.json", "application/json", "[{\"id\":1}]".getBytes(StandardCharsets.UTF_8));
        when(storage.put(eq(Bucket.TEST_SETS), any(), any(), anyLong(), eq("application/json")))
                .thenAnswer(inv -> new StoredObject(inv.getArgument(1), "deadbeef", json.getSize()));
        when(testSets.save(any())).thenThrow(new DataAccessResourceFailureException("db down"));

        assertThatThrownBy(() -> service.upload("TS-JSON", null, "classification", 1, null, json, agent))
                .isInstanceOf(DataAccessResourceFailureException.class);

        verify(storage).delete(eq(Bucket.TEST_SETS), any());
    }

    @Test
    void retireIsIdempotentAndThrows404ForUnknownId() {
        UUID id = UUID.randomUUID();
        TestSet ts = TestSet.create(id, "TS-1", null, "classification", 100, List.of("sex"),
                new StoredObject("test-sets/" + id + "/data", "hash", 50L), "agent-1");
        when(testSets.findById(id)).thenReturn(Optional.of(ts));

        TestSet retired1 = service.retire(id);
        assertThat(retired1.getRetiredAt()).isNotNull();

        TestSet retired2 = service.retire(id);
        assertThat(retired2.getRetiredAt()).isEqualTo(retired1.getRetiredAt());
        verify(audit, times(1)).record(eq(AuditAction.TEST_SET_RETIRED), eq("TEST_SET"), eq(id), any());

        UUID missingId = UUID.randomUUID();
        when(testSets.findById(missingId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.retire(missingId))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
