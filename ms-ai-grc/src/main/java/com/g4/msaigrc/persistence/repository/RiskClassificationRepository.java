package com.g4.msaigrc.persistence.repository;

import com.g4.msaigrc.persistence.entity.RiskClassificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface RiskClassificationRepository extends JpaRepository<RiskClassificationEntity, UUID> {
    Optional<RiskClassificationEntity> findByAiSystemId(UUID aiSystemId);
}
