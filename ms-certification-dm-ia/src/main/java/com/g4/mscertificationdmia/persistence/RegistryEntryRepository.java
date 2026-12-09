package com.g4.mscertificationdmia.persistence;

import com.g4.mscertificationdmia.domain.RegistryEntry;
import com.g4.mscertificationdmia.domain.RegistryStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RegistryEntryRepository
        extends JpaRepository<RegistryEntry, UUID>, JpaSpecificationExecutor<RegistryEntry> {

    Optional<RegistryEntry> findByAiId(String aiId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RegistryEntry r where r.id = :id")
    Optional<RegistryEntry> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RegistryEntry r where r.aiId = :aiId")
    Optional<RegistryEntry> findByAiIdForUpdate(@Param("aiId") String aiId);

    /** Entries whose re-certification date has come (spec 4.3 step 1). */
    @Query("select r from RegistryEntry r where r.status = :status and r.nextRecertificationAt <= :today")
    List<RegistryEntry> findDue(@Param("status") RegistryStatus status, @Param("today") LocalDate today);

    long countByStatus(RegistryStatus status);

    long countByStatusAndPublicSectorTrue(RegistryStatus status);
}
