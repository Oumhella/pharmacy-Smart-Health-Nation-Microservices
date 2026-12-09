package com.g4.msaigrc.persistence.repository;

import com.g4.msaigrc.persistence.entity.AuditEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AuditEventRepository extends JpaRepository<AuditEventEntity, Long> {
    List<AuditEventEntity> findAllByEntityTypeAndEntityIdOrderByOccurredAtAsc(String entityType, UUID entityId);
}
