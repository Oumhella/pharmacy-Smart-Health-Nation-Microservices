package com.g4.mscertificationdmia.persistence;

import com.g4.mscertificationdmia.domain.Decision;
import com.g4.mscertificationdmia.domain.DecisionKind;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface DecisionRepository extends JpaRepository<Decision, UUID> {

    List<Decision> findByDossierIdOrderByVersionNoAsc(UUID dossierId);

    List<Decision> findByAiIdOrderByVersionNoAsc(String aiId);

    List<Decision> findByKind(DecisionKind kind);

    /** Next version number for an AI's decision history (spec 5.3 rule 4). */
    @Query("select coalesce(max(d.versionNo), 0) + 1 from Decision d where d.aiId = :aiId")
    int nextVersionNo(@Param("aiId") String aiId);
}
