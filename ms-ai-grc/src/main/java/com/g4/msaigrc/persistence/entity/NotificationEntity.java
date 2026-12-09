package com.g4.msaigrc.persistence.entity;

import com.g4.msaigrc.domain.NotificationType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "notification")
public class NotificationEntity {
    @Id
    private UUID id;
    @Column(name = "recipient_uid", nullable = false, length = 128)
    private String recipientUid;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType type;
    @Column(name = "ai_system_id", nullable = false)
    private UUID aiSystemId;
    @Column(nullable = false, columnDefinition = "text")
    private String message;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "read_at")
    private Instant readAt;

    protected NotificationEntity() { }

    public NotificationEntity(UUID id, String recipientUid, NotificationType type, UUID aiSystemId, String message) {
        this.id = id;
        this.recipientUid = recipientUid;
        this.type = type;
        this.aiSystemId = aiSystemId;
        this.message = message;
        this.createdAt = Instant.now();
    }

    public UUID getId() { return id; }
    public String getRecipientUid() { return recipientUid; }
    public NotificationType getType() { return type; }
    public UUID getAiSystemId() { return aiSystemId; }
    public String getMessage() { return message; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReadAt() { return readAt; }
    public void markRead() { if (readAt == null) readAt = Instant.now(); }
}
