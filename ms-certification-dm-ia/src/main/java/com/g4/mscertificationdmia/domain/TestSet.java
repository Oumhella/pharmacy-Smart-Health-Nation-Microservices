package com.g4.mscertificationdmia.domain;

import com.g4.mscertificationdmia.storage.StoredObject;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "test_set")
public class TestSet implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String name;

    private String description;

    @Column(name = "task_type", nullable = false, length = 40)
    private String taskType;

    @Column(name = "record_count", nullable = false)
    private int recordCount;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "subgroup_attributes")
    private List<String> subgroupAttributes;

    @Column(name = "storage_key", nullable = false, length = 500)
    private String storageKey;

    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(name = "created_by_uid", nullable = false, length = 64)
    private String createdByUid;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "retired_at")
    private Instant retiredAt;

    @Transient
    private boolean newEntity;

    protected TestSet() {}

    public static TestSet create(UUID id, String name, String description, String taskType,
                                 int recordCount, List<String> subgroupAttributes,
                                 StoredObject stored, String createdByUid) {
        var ts = new TestSet();
        ts.id = id;
        ts.name = name;
        ts.description = description;
        ts.taskType = taskType;
        ts.recordCount = recordCount;
        ts.subgroupAttributes = subgroupAttributes == null || subgroupAttributes.isEmpty()
                ? List.of() : List.copyOf(subgroupAttributes);
        ts.storageKey = stored.storageKey();
        ts.sha256 = stored.sha256();
        ts.createdByUid = createdByUid;
        ts.createdAt = Instant.now();
        ts.newEntity = true;
        return ts;
    }

    /** Marks the test set retired (idempotent). Returns true if it transitioned from active to retired. */
    public boolean retire() {
        if (this.retiredAt != null) {
            return false;
        }
        this.retiredAt = Instant.now();
        return true;
    }

    public boolean isRetired() {
        return retiredAt != null;
    }

    @PostPersist
    @PostLoad
    void markNotNew() {
        this.newEntity = false;
    }

    @Override public UUID getId() { return id; }
    @Override public boolean isNew() { return newEntity; }

    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getTaskType() { return taskType; }
    public int getRecordCount() { return recordCount; }
    public List<String> getSubgroupAttributes() { return subgroupAttributes; }
    public String getStorageKey() { return storageKey; }
    public String getSha256() { return sha256; }
    public String getCreatedByUid() { return createdByUid; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getRetiredAt() { return retiredAt; }
}
