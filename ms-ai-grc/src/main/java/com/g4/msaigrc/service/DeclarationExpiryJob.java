package com.g4.msaigrc.service;

import com.g4.msaigrc.domain.AiSystemStatus;
import com.g4.msaigrc.domain.NotificationType;
import com.g4.msaigrc.domain.TransitionActor;
import com.g4.msaigrc.persistence.entity.AuditEventEntity;
import com.g4.msaigrc.persistence.entity.NotificationEntity;
import com.g4.msaigrc.persistence.repository.AiSystemRepository;
import com.g4.msaigrc.persistence.repository.AuditEventRepository;
import com.g4.msaigrc.persistence.repository.NotificationRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class DeclarationExpiryJob {
    private final AiSystemRepository aiSystems;
    private final DeclarationStateMachine stateMachine;
    private final AuditEventRepository audits;
    private final NotificationRepository notifications;
    public DeclarationExpiryJob(AiSystemRepository aiSystems, DeclarationStateMachine stateMachine,
            AuditEventRepository audits, NotificationRepository notifications) {
        this.aiSystems=aiSystems; this.stateMachine=stateMachine; this.audits=audits; this.notifications=notifications;
    }
    @Scheduled(cron="${app.expiry-job-cron:0 0 * * * *}")
    @Transactional
    public void expireDeclarations() {
        for (var ai : aiSystems.findAllByStatusAndIncompleteDeadlineLessThanEqual(AiSystemStatus.INCOMPLETE, Instant.now())) {
            var locked = aiSystems.findByIdForUpdate(ai.getId()).orElse(null);
            if (locked == null || locked.getStatus() != AiSystemStatus.INCOMPLETE || locked.getIncompleteDeadline() == null
                    || locked.getIncompleteDeadline().isAfter(Instant.now())) continue;
            var actor = new TransitionActor("SYSTEM", List.of("SYSTEM"));
            stateMachine.transition(locked.getId(), AiSystemStatus.ABANDONED, actor, "expiry-"+locked.getId());
            audits.save(new AuditEventEntity("SYSTEM", List.of("SYSTEM"), "DECLARATION_EXPIRED", "AI_SYSTEM", locked.getId(),
                    Map.of("reason", "INCOMPLETE_DEADLINE_PASSED"), "expiry-"+locked.getId()));
            notifications.save(new NotificationEntity(UUID.randomUUID(), ai.getOwnerUid(), NotificationType.INCOMPLETE_DECLARATION,
                    locked.getId(), "Votre déclaration incomplète a expiré et a été abandonnée."));
        }
    }
}
