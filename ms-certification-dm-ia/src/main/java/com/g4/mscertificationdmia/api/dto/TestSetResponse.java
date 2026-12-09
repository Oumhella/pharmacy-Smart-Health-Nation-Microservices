package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.TestSet;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Metadata only: storageKey and content are never exposed (spec 7.2, 10.3). */
public record TestSetResponse(
        UUID id,
        String name,
        String description,
        String taskType,
        int recordCount,
        List<String> subgroupAttributes,
        String sha256,
        Instant createdAt,
        Instant retiredAt) {

    public static TestSetResponse from(TestSet ts) {
        return new TestSetResponse(
                ts.getId(),
                ts.getName(),
                ts.getDescription(),
                ts.getTaskType(),
                ts.getRecordCount(),
                ts.getSubgroupAttributes(),
                ts.getSha256(),
                ts.getCreatedAt(),
                ts.getRetiredAt());
    }
}
