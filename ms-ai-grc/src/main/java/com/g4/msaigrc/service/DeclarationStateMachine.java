package com.g4.msaigrc.service;

import com.g4.msaigrc.domain.AiSystemStatus;
import com.g4.msaigrc.domain.TransitionActor;
import com.g4.msaigrc.persistence.entity.AiSystemEntity;
import com.g4.msaigrc.persistence.entity.AuditEventEntity;
import com.g4.msaigrc.persistence.repository.AiSystemRepository;
import com.g4.msaigrc.persistence.repository.AuditEventRepository;
import com.g4.msaigrc.web.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class DeclarationStateMachine {
    private static final Pattern SAFE_CORRELATION_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    private static final Map<AiSystemStatus, Set<AiSystemStatus>> ALLOWED_TRANSITIONS = Map.ofEntries(
            Map.entry(AiSystemStatus.SUBMITTED, Set.of(AiSystemStatus.INCOMPLETE, AiSystemStatus.PRE_CLASSIFIED)),
            Map.entry(AiSystemStatus.INCOMPLETE, Set.of(AiSystemStatus.SUBMITTED, AiSystemStatus.ABANDONED)),
            Map.entry(AiSystemStatus.ABANDONED, Set.of()),
            Map.entry(AiSystemStatus.PRE_CLASSIFIED, Set.of(AiSystemStatus.ASSIGNED)),
            Map.entry(AiSystemStatus.ASSIGNED, Set.of(AiSystemStatus.CLASSIFIED)),
            Map.entry(AiSystemStatus.CLASSIFIED, Set.of(AiSystemStatus.IMPACT_ANALYSIS, AiSystemStatus.REQUIREMENTS_REVIEW)),
            Map.entry(AiSystemStatus.IMPACT_ANALYSIS, Set.of(AiSystemStatus.REQUIREMENTS_REVIEW)),
            Map.entry(AiSystemStatus.REQUIREMENTS_REVIEW, Set.of(AiSystemStatus.REGISTERED, AiSystemStatus.REJECTED)),
            Map.entry(AiSystemStatus.REJECTED, Set.of()),
            Map.entry(AiSystemStatus.REGISTERED, Set.of())
    );

    private final AiSystemRepository aiSystemRepository;
    private final AuditEventRepository auditEventRepository;
    private final int declarationDeadlineDays;

    public DeclarationStateMachine(AiSystemRepository aiSystemRepository, AuditEventRepository auditEventRepository,
                                   @Value("${app.declaration-deadline-days:15}") int declarationDeadlineDays) {
        if (declarationDeadlineDays < 1) {
            throw new IllegalArgumentException("Declaration deadline days must be at least 1.");
        }
        this.aiSystemRepository = aiSystemRepository;
        this.auditEventRepository = auditEventRepository;
        this.declarationDeadlineDays = declarationDeadlineDays;
    }

    /** Applies exactly one allowed transition and its audit event atomically. */
    @Transactional
    public AiSystemEntity transition(UUID aiSystemId, AiSystemStatus nextStatus,
                                     TransitionActor actor, String correlationId) {
        if (actor == null) {
            throw new IllegalArgumentException("Transition actor is required.");
        }
        if (correlationId == null || !SAFE_CORRELATION_ID.matcher(correlationId).matches()) {
            throw new IllegalArgumentException("A valid correlation id is required for an audited transition.");
        }

        AiSystemEntity aiSystem = aiSystemRepository.findByIdForUpdate(aiSystemId)
                .orElseThrow(() -> new ApiException.NotFound("AI_SYSTEM_NOT_FOUND", "Cette déclaration est introuvable."));
        AiSystemStatus currentStatus = aiSystem.getStatus();
        if (nextStatus == null || !ALLOWED_TRANSITIONS.getOrDefault(currentStatus, Set.of()).contains(nextStatus)) {
            throw new ApiException.Conflict("DECLARATION_STATE_INVALID",
                    "Cette déclaration ne peut pas effectuer cette transition.");
        }

        aiSystem.transitionTo(nextStatus, declarationDeadlineDays);
        auditEventRepository.save(new AuditEventEntity(
                actor.uid(), actor.roles(), "STATUS_TRANSITION", "AI_SYSTEM", aiSystemId,
                Map.of("from", currentStatus.name(), "to", nextStatus.name()), correlationId));
        return aiSystem;
    }
}
