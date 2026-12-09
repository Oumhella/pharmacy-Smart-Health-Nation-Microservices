package com.g4.msaigrc.service;

import com.g4.msaigrc.api.dto.NotificationResponse;
import com.g4.msaigrc.persistence.entity.NotificationEntity;
import com.g4.msaigrc.persistence.repository.NotificationRepository;
import com.g4.msaigrc.web.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;

@Service
public class NotificationService {
    private final NotificationRepository repository;
    public NotificationService(NotificationRepository repository) { this.repository = repository; }
    @Transactional(readOnly=true)
    public List<NotificationResponse> list(String uid, boolean unread) {
        List<NotificationEntity> rows = unread ? repository.findAllByRecipientUidAndReadAtIsNullOrderByCreatedAtDesc(uid)
                : repository.findAllByRecipientUidOrderByCreatedAtDesc(uid);
        return rows.stream().map(NotificationService::response).toList();
    }
    @Transactional
    public NotificationResponse markRead(UUID id, String uid) {
        NotificationEntity notification = repository.findByIdAndRecipientUid(id, uid)
                .orElseThrow(() -> new ApiException.NotFound("NOTIFICATION_NOT_FOUND", "Cette notification est introuvable."));
        notification.markRead();
        return response(notification);
    }
    private static NotificationResponse response(NotificationEntity n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getAiSystemId(), n.getMessage(), n.getCreatedAt(), n.getReadAt());
    }
}
