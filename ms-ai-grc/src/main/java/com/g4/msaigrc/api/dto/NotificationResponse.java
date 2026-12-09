package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.NotificationType;
import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(UUID id, NotificationType type, UUID aiId, String message,
                                   Instant createdAt, Instant readAt) { }
