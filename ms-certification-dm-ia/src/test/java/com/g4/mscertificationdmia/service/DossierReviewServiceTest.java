package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditEventRepository;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.ComplementRequest;
import com.g4.mscertificationdmia.domain.DocType;
import com.g4.mscertificationdmia.domain.DossierStateException;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.domain.RiskClass;
import com.g4.mscertificationdmia.integration.S1AiSystem;
import com.g4.mscertificationdmia.integration.S1Client;
import com.g4.mscertificationdmia.persistence.ComplementRequestRepository;
import com.g4.mscertificationdmia.persistence.DocumentRepository;
import com.g4.mscertificationdmia.persistence.DossierRepository;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.security.Roles;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DossierReviewServiceTest {

    @Mock private S1Client s1;
    @Mock private DossierRepository dossiers;
    @Mock private DocumentRepository documents;
    @Mock private ComplementRequestRepository complements;
    @Mock private AuditEventRepository auditEvents;
    @Mock private AuditService audit;
    @Mock private TransactionTemplate tx;
    @Captor private ArgumentCaptor<Map<String, Object>> detailsCaptor;

    private DossierService service;

    private final CurrentUser researcher = new CurrentUser("u-1042", Set.of(Roles.CHERCHEUR));
    private final CurrentUser evaluator = new CurrentUser("agent-1", Set.of(Roles.AGENT_AGENCE));

    @BeforeEach
    void setUp() {
        lenient().when(tx.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> cb = inv.getArgument(0);
            return cb.doInTransaction(mock(TransactionStatus.class));
        });
        service = new DossierService(
                s1, dossiers, documents, complements, auditEvents, audit, tx, new ComplementProperties(15, 3),
                mock(com.g4.mscertificationdmia.persistence.DecisionRepository.class));
    }

    @Test
    void fullReviewFlowReachesInEvaluationAfterComplementRound() {
        UUID dossierId = UUID.randomUUID();
        CertificationDossier dossier = draftDossier(dossierId, "ai-7f3a21", "u-1042", RiskClass.MEDIUM);

        when(dossiers.findByIdForUpdate(dossierId)).thenReturn(Optional.of(dossier));
        when(dossiers.findById(dossierId)).thenReturn(Optional.of(dossier));
        when(documents.findActiveDocTypes(dossierId))
                .thenReturn(List.of(DocType.TECHNICAL_DOC, DocType.INTERNAL_TEST_RESULTS));

        // 1. Researcher submits DRAFT -> SUBMITTED
        service.submit(dossierId, null, researcher);
        assertThat(dossier.getStatus()).isEqualTo(DossierStatus.SUBMITTED);

        // 2. Evaluator claims SUBMITTED -> UNDER_REVIEW with M1 snapshot refresh (MEDIUM -> HIGH)
        S1AiSystem refreshed = new S1AiSystem(
                "ai-7f3a21", "RadioAssist v2", "1.3.0", "Lab X Updated",
                true, "HIGH", "REGISTERED", true, "u-1042");
        when(s1.get("ai-7f3a21", "jwt-agent")).thenReturn(refreshed);

        service.claim(dossierId, evaluator, "jwt-agent");
        assertThat(dossier.getStatus()).isEqualTo(DossierStatus.UNDER_REVIEW);
        assertThat(dossier.getAssignedEvaluatorUid()).isEqualTo("agent-1");
        assertThat(dossier.getRiskClassSnapshot()).isEqualTo(RiskClass.HIGH);
        assertThat(dossier.getAiNameSnapshot()).isEqualTo("RadioAssist v2");
        assertThat(dossier.getAiVersion()).isEqualTo("1.3.0");

        // 3. Evaluator requests complement (round 1, 15-day deadline)
        when(complements.save(any(ComplementRequest.class))).thenAnswer(inv -> {
            ComplementRequest c = inv.getArgument(0);
            ReflectionTestUtils.setField(c, "id", UUID.randomUUID());
            return c;
        });
        ComplementRequest req = service.requestComplement(dossierId, "  Add external security audit  ", evaluator);
        assertThat(dossier.getStatus()).isEqualTo(DossierStatus.COMPLEMENT_REQUESTED);
        assertThat(dossier.getComplementRound()).isEqualTo(1);
        assertThat(req.getRound()).isEqualTo(1);
        assertThat(req.getMessage()).isEqualTo("Add external security audit");
        assertThat(Duration.between(req.getRequestedAt(), req.getDueAt())).isEqualTo(Duration.ofDays(15));

        // 4. Researcher uploads SECURITY_AUDIT and re-submits with an answer message
        when(documents.findActiveDocTypes(dossierId))
                .thenReturn(List.of(DocType.TECHNICAL_DOC, DocType.INTERNAL_TEST_RESULTS, DocType.SECURITY_AUDIT));
        when(complements.findFirstByDossierIdAndAnsweredAtIsNullOrderByRoundDesc(dossierId))
                .thenReturn(Optional.of(req));

        service.submit(dossierId, "Uploaded the external security audit.", researcher);
        assertThat(dossier.getStatus()).isEqualTo(DossierStatus.SUBMITTED);
        assertThat(req.getAnsweredAt()).isNotNull();

        // 5. Evaluator re-claims and accepts -> IN_EVALUATION
        service.claim(dossierId, evaluator, "jwt-agent");
        service.accept(dossierId, evaluator);
        assertThat(dossier.getStatus()).isEqualTo(DossierStatus.IN_EVALUATION);

        verify(audit).record(eq(AuditAction.DOSSIER_ACCEPTED), eq("DOSSIER"), eq(dossierId),
                eq(Map.of("from", "UNDER_REVIEW", "to", "IN_EVALUATION")));
    }

    @Test
    void claimFailsWith409WhenAiIsNoLongerRegisteredInS1() {
        UUID dossierId = UUID.randomUUID();
        CertificationDossier dossier = draftDossier(dossierId, "ai-7f3a21", "u-1042", RiskClass.HIGH);
        dossier.transitionTo(DossierStatus.SUBMITTED);

        when(dossiers.findById(dossierId)).thenReturn(Optional.of(dossier));
        when(s1.get("ai-7f3a21", "jwt-agent")).thenReturn(new S1AiSystem(
                "ai-7f3a21", "RadioAssist", "1.2.0", "Lab X",
                true, "HIGH", "REJECTED", true, "u-1042"));

        assertThatThrownBy(() -> service.claim(dossierId, evaluator, "jwt-agent"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("AI_NOT_REGISTERED");
                });
        assertThat(dossier.getStatus()).isEqualTo(DossierStatus.SUBMITTED);
    }

    @Test
    void claimRejectsNonSubmittedDossierBeforeCallingS1() {
        UUID dossierId = UUID.randomUUID();
        CertificationDossier dossier = draftDossier(dossierId, "ai-7f3a21", "u-1042", RiskClass.LOW);

        when(dossiers.findById(dossierId)).thenReturn(Optional.of(dossier));

        assertThatThrownBy(() -> service.claim(dossierId, evaluator, "jwt-agent"))
                .isInstanceOf(DossierStateException.class);
        verify(s1, never()).get(any(), any());
    }

    @Test
    void requestComplementRejectsAfterMaxRoundsReached() {
        UUID dossierId = UUID.randomUUID();
        CertificationDossier dossier = draftDossier(dossierId, "ai-7f3a21", "u-1042", RiskClass.LOW);
        dossier.transitionTo(DossierStatus.SUBMITTED);
        dossier.claim("agent-1", new S1AiSystem(
                "ai-7f3a21", "RadioAssist", "1.2.0", "Lab X",
                false, "LOW", "REGISTERED", false, "u-1042"), RiskClass.LOW);
        ReflectionTestUtils.setField(dossier, "complementRound", 3);

        when(dossiers.findByIdForUpdate(dossierId)).thenReturn(Optional.of(dossier));

        assertThatThrownBy(() -> service.requestComplement(dossierId, "4th round?", evaluator))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("COMPLEMENT_LIMIT_REACHED");
                });
        verify(complements, never()).save(any());
    }

    @Test
    void acceptRejectsWhenNotUnderReview() {
        UUID dossierId = UUID.randomUUID();
        CertificationDossier dossier = draftDossier(dossierId, "ai-7f3a21", "u-1042", RiskClass.LOW);
        dossier.transitionTo(DossierStatus.SUBMITTED);

        when(dossiers.findByIdForUpdate(dossierId)).thenReturn(Optional.of(dossier));

        assertThatThrownBy(() -> service.accept(dossierId, evaluator))
                .isInstanceOf(DossierStateException.class);
    }

    @Test
    void submitAfterClaimFailureOrComplementPropagatesDetails() {
        UUID dossierId = UUID.randomUUID();
        CertificationDossier dossier = draftDossier(dossierId, "ai-7f3a21", "u-1042", RiskClass.LOW);
        dossier.transitionTo(DossierStatus.SUBMITTED);
        dossier.claim("agent-1", new S1AiSystem(
                "ai-7f3a21", "RadioAssist", "1.2.0", "Lab X",
                false, "LOW", "REGISTERED", false, "u-1042"), RiskClass.LOW);
        dossier.requestComplement(3);
        ComplementRequest open = ComplementRequest.create(
                dossierId, "agent-1", "Clarify metric", 1, Instant.now(), Instant.now().plus(Duration.ofDays(15)));
        ReflectionTestUtils.setField(open, "id", UUID.randomUUID());

        when(dossiers.findByIdForUpdate(dossierId)).thenReturn(Optional.of(dossier));
        when(documents.findActiveDocTypes(dossierId))
                .thenReturn(List.of(DocType.TECHNICAL_DOC, DocType.INTERNAL_TEST_RESULTS));
        when(complements.findFirstByDossierIdAndAnsweredAtIsNullOrderByRoundDesc(dossierId))
                .thenReturn(Optional.of(open));

        service.submit(dossierId, "Added metric clarification", researcher);

        verify(audit).record(eq(AuditAction.DOSSIER_SUBMITTED), eq("DOSSIER"), eq(dossierId), detailsCaptor.capture());
        assertThat(detailsCaptor.getValue())
                .containsEntry("from", "COMPLEMENT_REQUESTED")
                .containsEntry("to", "SUBMITTED")
                .containsEntry("complementRound", 1)
                .containsEntry("message", "Added metric clarification");
    }

    private static CertificationDossier draftDossier(UUID id, String aiId, String ownerUid, RiskClass riskClass) {
        S1AiSystem ai = new S1AiSystem(
                aiId, "RadioAssist", "1.2.0", "Lab X",
                riskClass == RiskClass.HIGH, riskClass.name(), "REGISTERED",
                riskClass == RiskClass.HIGH, ownerUid);
        CertificationDossier d = CertificationDossier.draftFrom(ai, riskClass, ownerUid);
        ReflectionTestUtils.setField(d, "id", id);
        ReflectionTestUtils.setField(d, "openedAt", Instant.now());
        ReflectionTestUtils.setField(d, "updatedAt", Instant.now());
        return d;
    }
}
