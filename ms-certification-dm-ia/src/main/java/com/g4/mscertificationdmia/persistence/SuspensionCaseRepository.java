package com.g4.mscertificationdmia.persistence;

import com.g4.mscertificationdmia.domain.SuspensionCase;
import com.g4.mscertificationdmia.domain.SuspensionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SuspensionCaseRepository extends JpaRepository<SuspensionCase, UUID> {

    Optional<SuspensionCase> findByReceivedFromAndIdempotencyKey(String receivedFrom, String idempotencyKey);

    Optional<SuspensionCase> findByIncidentId(String incidentId);

    Page<SuspensionCase> findByStatus(SuspensionStatus status, Pageable pageable);

    List<SuspensionCase> findByStatusNot(SuspensionStatus status);

    long countByStatus(SuspensionStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from SuspensionCase c where c.id = :id")
    Optional<SuspensionCase> findByIdForUpdate(@Param("id") UUID id);
}
