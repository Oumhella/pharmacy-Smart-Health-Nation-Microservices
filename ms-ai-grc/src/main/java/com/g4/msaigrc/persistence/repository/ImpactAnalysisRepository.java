package com.g4.msaigrc.persistence.repository;

import com.g4.msaigrc.persistence.entity.ImpactAnalysisEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ImpactAnalysisRepository extends JpaRepository<ImpactAnalysisEntity, UUID> {
    List<ImpactAnalysisEntity> findAllByAiSystemIdOrderByCreatedAtAsc(UUID aiSystemId);
}
