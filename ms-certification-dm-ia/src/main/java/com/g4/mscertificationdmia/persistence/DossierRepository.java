package com.g4.mscertificationdmia.persistence;

import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.domain.DossierType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DossierRepository
        extends JpaRepository<CertificationDossier, UUID>, JpaSpecificationExecutor<CertificationDossier> {

    boolean existsByAiIdAndStatusNotIn(String aiId, Collection<DossierStatus> statuses);

    Page<CertificationDossier> findByOwnerUid(String ownerUid, Pageable pageable);

    /** Re-certification job idempotency (unique constraint uq_recert). */
    boolean existsByRecertEntryIdAndRecertDueDate(UUID recertEntryId, LocalDate recertDueDate);

    /** The dossier whose certification created or last renewed the registry entry. */
    Optional<CertificationDossier> findFirstByAiIdAndStatusOrderByClosedAtDesc(String aiId, DossierStatus status);

    @Query("select d.status, count(d) from CertificationDossier d group by d.status")
    List<Object[]> countByStatus();

    /** Decided INITIAL dossiers, for the processing-time indicators. */
    List<CertificationDossier> findByTypeAndStatusIn(DossierType type, Collection<DossierStatus> statuses);

    /** SELECT ... FOR UPDATE: serializes upload, delete, submit and withdraw on the same dossier. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from CertificationDossier d where d.id = :id")
    Optional<CertificationDossier> findByIdForUpdate(@Param("id") UUID id);
}
