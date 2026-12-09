package com.g4.mscertificationdmia.persistence;

import com.g4.mscertificationdmia.domain.OutboxStatus;
import com.g4.mscertificationdmia.domain.S3DecisionOutbox;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface S3DecisionOutboxRepository extends JpaRepository<S3DecisionOutbox, UUID> {

    List<S3DecisionOutbox> findBySuspensionCaseIdOrderByCreatedAtAsc(UUID suspensionCaseId);

    boolean existsByIdempotencyKey(String idempotencyKey);

    long countByStatus(OutboxStatus status);

    /** Ids of deliveries that are due, oldest first. */
    @Query(value = "select id from s3_decision_outbox where status = 'EN_ATTENTE' and next_attempt_at <= :now "
            + "order by next_attempt_at limit :limit", nativeQuery = true)
    List<UUID> findDueIds(@Param("now") Instant now, @Param("limit") int limit);

    /** Locks one due row; another dispatcher skips it instead of sending it twice. */
    @Query(value = "select * from s3_decision_outbox where id = :id and status = 'EN_ATTENTE' "
            + "for update skip locked", nativeQuery = true)
    Optional<S3DecisionOutbox> lockIfPending(@Param("id") UUID id);
}
