package com.g4.mscertificationdmia.persistence;

import com.g4.mscertificationdmia.domain.Evaluation;
import com.g4.mscertificationdmia.domain.EvaluationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface EvaluationRepository extends JpaRepository<Evaluation, UUID> {

    List<Evaluation> findByDossierIdOrderByStartedAtDesc(UUID dossierId);

    boolean existsByDossierIdAndStatusIn(UUID dossierId, Collection<EvaluationStatus> statuses);

    Optional<Evaluation> findFirstByDossierIdAndStatusOrderByFinalizedAtDesc(UUID dossierId, EvaluationStatus status);

    List<Evaluation> findByStatus(EvaluationStatus status);

    long countByStatus(EvaluationStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Evaluation e where e.id = :id")
    Optional<Evaluation> findByIdForUpdate(@Param("id") UUID id);
}
