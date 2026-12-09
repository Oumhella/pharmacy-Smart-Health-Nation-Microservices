package com.g4.mscertificationdmia.api;

import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.ComplementRequest;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.domain.RiskClass;
import com.g4.mscertificationdmia.integration.S1AiSystem;
import com.g4.mscertificationdmia.security.JsonSecurityErrorHandler;
import com.g4.mscertificationdmia.security.RoleMapper;
import com.g4.mscertificationdmia.security.SecurityConfig;
import com.g4.mscertificationdmia.service.DossierService;
import com.g4.mscertificationdmia.service.DossierService.DossierDetail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = DossierController.class)
@Import({SecurityConfig.class, RoleMapper.class, JsonSecurityErrorHandler.class, GlobalExceptionHandler.class})
class DossierReviewControllerTest {

    @Autowired private MockMvc mvc;

    @MockitoBean private DossierService service;
    @MockitoBean private JwtDecoder jwtDecoder;

    @BeforeEach
    void stubTokens() {
        when(jwtDecoder.decode("researcher-token")).thenReturn(Jwt.withTokenValue("researcher-token")
                .header("alg", "RS256")
                .claim("uid", "u-1042")
                .claim("roles", List.of("CHERCHEUR"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build());
        when(jwtDecoder.decode("agent-token")).thenReturn(Jwt.withTokenValue("agent-token")
                .header("alg", "RS256")
                .claim("uid", "agent-1")
                .claim("roles", List.of("AGENT_AGENCE"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build());
    }

    @Test
    void claimRequiresAgentRoleAndReturnsDossier() throws Exception {
        UUID id = UUID.randomUUID();
        CertificationDossier claimed = sampleDossier(id, DossierStatus.UNDER_REVIEW, "agent-1");
        when(service.claim(eq(id), any(), eq("agent-token"))).thenReturn(claimed);

        mvc.perform(post("/api/v1/certification/dossiers/{id}/claim", id))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        mvc.perform(post("/api/v1/certification/dossiers/{id}/claim", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer researcher-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mvc.perform(post("/api/v1/certification/dossiers/{id}/claim", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer agent-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));
    }

    @Test
    void requestComplementValidatesBodyAndReturns201() throws Exception {
        UUID id = UUID.randomUUID();
        UUID compId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-05T10:00:00Z");
        Instant due = now.plus(Duration.ofDays(15));
        ComplementRequest cr = ComplementRequest.create(id, "agent-1", "Add security audit.", 1, now, due);
        ReflectionTestUtils.setField(cr, "id", compId);

        when(service.requestComplement(eq(id), eq("Add security audit."), any())).thenReturn(cr);

        mvc.perform(post("/api/v1/certification/dossiers/{id}/complements", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer agent-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mvc.perform(post("/api/v1/certification/dossiers/{id}/complements", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer agent-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Add security audit.\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(compId.toString()))
                .andExpect(jsonPath("$.round").value(1))
                .andExpect(jsonPath("$.dueAt").value(due.toString()));
    }

    @Test
    void submitAcceptsOptionalBodyAndAcceptMovesToInEvaluation() throws Exception {
        UUID id = UUID.randomUUID();
        CertificationDossier submitted = sampleDossier(id, DossierStatus.SUBMITTED, "agent-1");
        CertificationDossier inEval = sampleDossier(id, DossierStatus.IN_EVALUATION, "agent-1");

        when(service.submit(eq(id), eq(null), any())).thenReturn(submitted);
        when(service.submit(eq(id), eq("Added audit"), any())).thenReturn(submitted);
        when(service.accept(eq(id), any())).thenReturn(inEval);

        // Submit without body
        mvc.perform(post("/api/v1/certification/dossiers/{id}/submit", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer researcher-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        // Submit with answer message
        mvc.perform(post("/api/v1/certification/dossiers/{id}/submit", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer researcher-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Added audit\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        // Accept requires AGENT_AGENCE
        mvc.perform(post("/api/v1/certification/dossiers/{id}/accept", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer researcher-token"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/certification/dossiers/{id}/accept", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer agent-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_EVALUATION"));
    }

    @Test
    void detailIncludesComplementRequestsAndMasksEvaluatorForResearcher() throws Exception {
        UUID id = UUID.randomUUID();
        CertificationDossier dossier = sampleDossier(id, DossierStatus.COMPLEMENT_REQUESTED, "agent-1");
        ReflectionTestUtils.setField(dossier, "complementRound", 1);
        Instant now = Instant.parse("2026-12-05T10:00:00Z");
        ComplementRequest cr = ComplementRequest.create(
                id, "agent-1", "Please attach audit", 1, now, now.plus(Duration.ofDays(15)));
        ReflectionTestUtils.setField(cr, "id", UUID.randomUUID());

        when(service.detail(eq(id), any())).thenReturn(new DossierDetail(dossier, List.of(), List.of(cr), List.of()));

        mvc.perform(get("/api/v1/certification/dossiers/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer researcher-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.complementRound").value(1))
                .andExpect(jsonPath("$.assignedEvaluatorUid").doesNotExist())
                .andExpect(jsonPath("$.complementRequests[0].message").value("Please attach audit"));

        mvc.perform(get("/api/v1/certification/dossiers/{id}", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer agent-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedEvaluatorUid").value("agent-1"))
                .andExpect(jsonPath("$.complementRequests[0].round").value(1));
    }

    private static CertificationDossier sampleDossier(UUID id, DossierStatus targetStatus, String evaluatorUid) {
        S1AiSystem ai = new S1AiSystem(
                "ai-7f3a21", "RadioAssist", "1.2.0", "Lab X",
                true, "HIGH", "REGISTERED", true, "u-1042");
        CertificationDossier d = CertificationDossier.draftFrom(ai, RiskClass.HIGH, "u-1042");
        ReflectionTestUtils.setField(d, "id", id);
        ReflectionTestUtils.setField(d, "openedAt", Instant.now());
        ReflectionTestUtils.setField(d, "updatedAt", Instant.now());
        if (targetStatus != DossierStatus.DRAFT) {
            d.transitionTo(DossierStatus.SUBMITTED);
        }
        if (targetStatus == DossierStatus.UNDER_REVIEW || targetStatus == DossierStatus.COMPLEMENT_REQUESTED
                || targetStatus == DossierStatus.IN_EVALUATION) {
            d.claim(evaluatorUid, ai, RiskClass.HIGH);
        }
        if (targetStatus == DossierStatus.COMPLEMENT_REQUESTED) {
            d.requestComplement(3);
        } else if (targetStatus == DossierStatus.IN_EVALUATION) {
            d.acceptForEvaluation();
        }
        return d;
    }
}
