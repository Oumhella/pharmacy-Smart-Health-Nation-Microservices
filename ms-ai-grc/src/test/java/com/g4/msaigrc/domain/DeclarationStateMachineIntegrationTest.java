package com.g4.msaigrc.domain;

import com.g4.msaigrc.persistence.entity.AiSystemEntity;
import com.g4.msaigrc.persistence.entity.AuditEventEntity;
import com.g4.msaigrc.persistence.repository.AiSystemRepository;
import com.g4.msaigrc.persistence.repository.AuditEventRepository;
import com.g4.msaigrc.service.DeclarationStateMachine;
import com.g4.msaigrc.web.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(DeclarationStateMachine.class)
@Testcontainers
class DeclarationStateMachineIntegrationTest {
    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private AiSystemRepository aiSystemRepository;
    @Autowired
    private AuditEventRepository auditEventRepository;
    @Autowired
    private DeclarationStateMachine stateMachine;

    private UUID aiId;

    @BeforeEach
    void createSubmittedDeclaration() {
        aiId = UUID.randomUUID();
        aiSystemRepository.saveAndFlush(new AiSystemEntity(aiId, "researcher-42", "RadioAssist", "1.2",
                "Lab X", true, "Support radiology review", null, AiSystemStatus.SUBMITTED));
    }

    @Test
    void allowedTransitionUpdatesStateAndWritesAuditedEvent() {
        Instant beforeTransition = Instant.now();

        AiSystemEntity updated = stateMachine.transition(aiId, AiSystemStatus.INCOMPLETE,
                new TransitionActor("agent-7", List.of("AGENT_AGENCE")), "phase3-test-001");

        assertThat(updated.getStatus()).isEqualTo(AiSystemStatus.INCOMPLETE);
        assertThat(updated.getIncompleteSince()).isAfterOrEqualTo(beforeTransition);
        assertThat(updated.getIncompleteDeadline()).isAfter(updated.getIncompleteSince());
        List<AuditEventEntity> events = auditEventRepository
                .findAllByEntityTypeAndEntityIdOrderByOccurredAtAsc("AI_SYSTEM", aiId);
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().getActorUid()).isEqualTo("agent-7");
        assertThat(events.getFirst().getActorRoles()).containsExactly("AGENT_AGENCE");
        assertThat(events.getFirst().getAction()).isEqualTo("STATUS_TRANSITION");
        assertThat(events.getFirst().getCorrelationId()).isEqualTo("phase3-test-001");
        assertThat(events.getFirst().getDetails()).containsExactlyInAnyOrderEntriesOf(
                Map.of("from", "SUBMITTED", "to", "INCOMPLETE"));
    }

    @Test
    void illegalTransitionIsRejectedWithoutChangingStateOrWritingAudit() {
        assertThatThrownBy(() -> stateMachine.transition(aiId, AiSystemStatus.REGISTERED,
                new TransitionActor("agent-7", List.of("AGENT_AGENCE")), "phase3-test-002"))
                .isInstanceOf(ApiException.Conflict.class)
                .hasMessage("Cette déclaration ne peut pas effectuer cette transition.");
        assertThat(aiSystemRepository.findById(aiId).orElseThrow().getStatus()).isEqualTo(AiSystemStatus.SUBMITTED);
        assertThat(auditEventRepository.findAllByEntityTypeAndEntityIdOrderByOccurredAtAsc("AI_SYSTEM", aiId))
                .isEmpty();
    }

    @Test
    void resubmissionTransitionKeepsTheSameAiIdAndClearsTheOldDeadline() {
        Instant beforeResubmission = Instant.now();
        stateMachine.transition(aiId, AiSystemStatus.INCOMPLETE,
                new TransitionActor("system-1", List.of()), "phase3-test-003");
        stateMachine.transition(aiId, AiSystemStatus.SUBMITTED,
                new TransitionActor("researcher-42", List.of("CHERCHEUR")), "phase3-test-004");

        AiSystemEntity persisted = aiSystemRepository.findById(aiId).orElseThrow();
        assertThat(persisted.getId()).isEqualTo(aiId);
        assertThat(persisted.getStatus()).isEqualTo(AiSystemStatus.SUBMITTED);
        assertThat(persisted.getSubmittedAt()).isAfterOrEqualTo(beforeResubmission);
        assertThat(persisted.getIncompleteSince()).isNull();
        assertThat(persisted.getIncompleteDeadline()).isNull();
        assertThat(auditEventRepository.findAllByEntityTypeAndEntityIdOrderByOccurredAtAsc("AI_SYSTEM", aiId))
                .hasSize(2);
    }

    @Test
    void auditRowsAreAppendOnly() {
        stateMachine.transition(aiId, AiSystemStatus.INCOMPLETE,
                new TransitionActor("agent-7", List.of("AGENT_AGENCE")), "phase3-test-005");
        AuditEventEntity event = auditEventRepository
                .findAllByEntityTypeAndEntityIdOrderByOccurredAtAsc("AI_SYSTEM", aiId).getFirst();

        assertThatThrownBy(() -> {
            auditEventRepository.delete(event);
            auditEventRepository.flush();
        }).isInstanceOf(RuntimeException.class);
    }
}
