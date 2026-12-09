package com.g4.msaigrc.persistence.repository;

import com.g4.msaigrc.domain.NotificationType;
import com.g4.msaigrc.persistence.entity.NotificationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<NotificationEntity, UUID> {
    List<NotificationEntity> findAllByRecipientUidOrderByCreatedAtDesc(String recipientUid);
    List<NotificationEntity> findAllByRecipientUidAndReadAtIsNullOrderByCreatedAtDesc(String recipientUid);
    long countByType(NotificationType type);
    java.util.Optional<NotificationEntity> findByIdAndRecipientUid(UUID id, String recipientUid);
}
