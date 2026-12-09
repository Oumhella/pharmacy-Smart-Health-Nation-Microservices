package com.g4.msaigrc.persistence.repository;

import com.g4.msaigrc.persistence.entity.RequirementEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RequirementRepository extends JpaRepository<RequirementEntity, UUID> {
    List<RequirementEntity> findAllByAiSystemIdOrderByCodeAsc(UUID aiSystemId);
}
