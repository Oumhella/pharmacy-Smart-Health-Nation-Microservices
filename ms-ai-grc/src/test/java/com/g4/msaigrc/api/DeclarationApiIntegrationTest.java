package com.g4.msaigrc.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msaigrc.domain.AiSystemStatus;
import com.g4.msaigrc.persistence.repository.AiSystemRepository;
import com.g4.msaigrc.persistence.repository.AuditEventRepository;
import com.g4.msaigrc.persistence.repository.NotificationRepository;
import com.g4.msaigrc.service.DeclarationExpiryJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"eureka.client.enabled=false", "docs.public=true"})
@AutoConfigureMockMvc
@Testcontainers
class DeclarationApiIntegrationTest {
    private static final String BASE = "/api/v1/ai-grc/ai-systems";

    @Container
    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private AiSystemRepository aiSystemRepository;
    @Autowired
    private AuditEventRepository auditEventRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private DeclarationExpiryJob expiryJob;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private String researcherUid;

    @BeforeEach
    void setResearcherUid() {
        researcherUid = "researcher-" + UUID.randomUUID();
    }

    @Test
    void incompleteSubmissionReceivesStableIdAndMissingFieldList() throws Exception {
        MvcResult result = mvc.perform(post(BASE).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"publicSector\":true}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("INCOMPLETE"))
                .andExpect(jsonPath("$.complete").value(false))
                .andExpect(jsonPath("$.incompleteDeadline").isNotEmpty())
                .andReturn();

        assertThat(objectMapper.readTree(result.getResponse().getContentAsString()).get("missingFields"))
                .isEqualTo(objectMapper.valueToTree(List.of(
                        "name", "organization", "intendedUse", "questionnaire.influencesClinicalDecision",
                        "questionnaire.humanOversight", "questionnaire.patientImpact")));

        UUID aiId = responseAiId(result);
        var declaration = aiSystemRepository.findById(aiId).orElseThrow();
        assertThat(declaration.getOwnerUid()).isEqualTo(researcherUid);
        assertThat(declaration.getStatus()).isEqualTo(AiSystemStatus.INCOMPLETE);
        assertThat(auditEventRepository.findAllByEntityTypeAndEntityIdOrderByOccurredAtAsc("AI_SYSTEM", aiId))
                .hasSize(2);
    }

    @Test
    void completeSubmissionIsStoredAsSubmitted() throws Exception {
        MvcResult result = mvc.perform(post(BASE).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content(completeBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PRE_CLASSIFIED"))
                .andExpect(jsonPath("$.complete").value(true))
                .andReturn();
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString()).get("missingFields")).isEmpty();
    }

    @Test
    void patchAndResubmitCompleteTheSameDeclarationId() throws Exception {
        MvcResult submitted = mvc.perform(post(BASE).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"publicSector\":true}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID aiId = responseAiId(submitted);

        mvc.perform(patch(BASE + "/" + aiId).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content(completePatchBody()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INCOMPLETE"))
                .andExpect(jsonPath("$.complete").value(true));

        Instant beforeResubmit = aiSystemRepository.findById(aiId).orElseThrow().getSubmittedAt();
        mvc.perform(post(BASE + "/" + aiId + "/resubmit").with(researcher(researcherUid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiId").value(aiId.toString()))
                .andExpect(jsonPath("$.status").value("PRE_CLASSIFIED"))
                .andExpect(jsonPath("$.complete").value(true));

        var persisted = aiSystemRepository.findById(aiId).orElseThrow();
        assertThat(persisted.getId()).isEqualTo(aiId);
        assertThat(persisted.getStatus()).isEqualTo(AiSystemStatus.PRE_CLASSIFIED);
        assertThat(persisted.getSubmittedAt()).isAfterOrEqualTo(beforeResubmit);
        assertThat(persisted.getIncompleteDeadline()).isNull();
    }

    @Test
    void stillIncompleteResubmissionKeepsSameIdAndStartsNewDeadline() throws Exception {
        MvcResult submitted = mvc.perform(post(BASE).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"publicSector\":false}"))
                .andExpect(status().isCreated())
                .andReturn();
        UUID aiId = responseAiId(submitted);
        Instant oldDeadline = aiSystemRepository.findById(aiId).orElseThrow().getIncompleteDeadline();

        mvc.perform(post(BASE + "/" + aiId + "/resubmit").with(researcher(researcherUid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiId").value(aiId.toString()))
                .andExpect(jsonPath("$.status").value("INCOMPLETE"))
                .andExpect(jsonPath("$.complete").value(false));

        var persisted = aiSystemRepository.findById(aiId).orElseThrow();
        assertThat(persisted.getId()).isEqualTo(aiId);
        assertThat(persisted.getStatus()).isEqualTo(AiSystemStatus.INCOMPLETE);
        assertThat(persisted.getIncompleteDeadline()).isAfter(oldDeadline);
        assertThat(auditEventRepository.findAllByEntityTypeAndEntityIdOrderByOccurredAtAsc("AI_SYSTEM", aiId))
                .hasSize(4);
    }

    @Test
    void researcherListAndPatchAreRestrictedToTheOwner() throws Exception {
        MvcResult mine = mvc.perform(post(BASE).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content(completeBody()))
                .andExpect(status().isCreated())
                .andReturn();
        UUID mineId = responseAiId(mine);
        String otherUid = "researcher-" + UUID.randomUUID();
        MvcResult other = mvc.perform(post(BASE).with(researcher(otherUid))
                        .contentType(MediaType.APPLICATION_JSON).content(completeBody()))
                .andExpect(status().isCreated())
                .andReturn();
        UUID otherId = responseAiId(other);

        mvc.perform(get(BASE).with(researcher(researcherUid)).param("owner", "me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].aiId").value(mineId.toString()));

        mvc.perform(patch(BASE + "/" + otherId).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Intrusion\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("AI_SYSTEM_NOT_FOUND"));

        mvc.perform(get(BASE).with(researcher(researcherUid)).param("owner", otherUid))
                .andExpect(status().isBadRequest());
    }

    @Test
    void agencyAgentCannotSubmitResearcherDeclaration() throws Exception {
        mvc.perform(post(BASE).with(agent("agent-" + UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON).content(completeBody()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void agentClaimsAndOverridesClassificationWhichBecomesVisibleToOwner() throws Exception {
        MvcResult submitted = mvc.perform(post(BASE).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content(completeBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PRE_CLASSIFIED"))
                .andReturn();
        UUID aiId = responseAiId(submitted);
        String agentUid = "agent-" + UUID.randomUUID();

        mvc.perform(get(BASE + "/" + aiId + "/risk-classification").with(researcher(researcherUid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autoClass").doesNotExist())
                .andExpect(jsonPath("$.riskClass").doesNotExist());
        mvc.perform(get(BASE + "/" + aiId + "/risk-class").with(researcher(researcherUid)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RISK_CLASS_NOT_VALIDATED"));

        MvcResult queue = mvc.perform(get(BASE + "/queue").with(agent(agentUid)))
                .andExpect(status().isOk()).andReturn();
        assertThat(objectMapper.readTree(queue.getResponse().getContentAsString()).get("content").toString())
                .contains(aiId.toString(), "MEDIUM");
        mvc.perform(post(BASE + "/" + aiId + "/claim").with(agent(agentUid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ASSIGNED"));
        mvc.perform(post(BASE + "/" + aiId + "/risk-classification/validate").with(agent(agentUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"riskClass\":\"HIGH\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post(BASE + "/" + aiId + "/risk-classification/validate").with(agent(agentUid))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"riskClass\":\"HIGH\",\"justification\":\"Agent review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLASSIFIED"))
                .andExpect(jsonPath("$.autoClass").value("MEDIUM"))
                .andExpect(jsonPath("$.riskClass").value("HIGH"))
                .andExpect(jsonPath("$.overridden").value(true));
        mvc.perform(get(BASE + "/" + aiId + "/risk-class").with(researcher(researcherUid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.riskClass").value("HIGH"))
                .andExpect(jsonPath("$.autoClass").doesNotExist());

        MvcResult analysis = mvc.perform(post(BASE + "/" + aiId + "/impact-analyses").with(agent(agentUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Impact analysis details\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cndpOpinion").doesNotExist())
                .andReturn();
        UUID analysisId = UUID.fromString(objectMapper.readTree(analysis.getResponse().getContentAsString())
                .get("analysisId").asText());
        mvc.perform(patch(BASE + "/" + aiId + "/impact-analyses/" + analysisId).with(agent(agentUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"opinion\":\"Favorable with conditions\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cndpOpinion").value("Favorable with conditions"))
                .andExpect(jsonPath("$.cndpOpinionAt").isNotEmpty());
        mvc.perform(post(BASE + "/" + aiId + "/impact-analyses").with(agent(agentUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Duplicate\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void compliantDeclarationCanBePublishedAndFoundInRegistry() throws Exception {
        UUID aiId = responseAiId(mvc.perform(post(BASE).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content(completeBody()))
                .andExpect(status().isCreated()).andReturn());
        String agentUid = "agent-" + UUID.randomUUID();
        mvc.perform(post(BASE + "/" + aiId + "/claim").with(agent(agentUid))).andExpect(status().isOk());
        mvc.perform(post(BASE + "/" + aiId + "/risk-classification/validate").with(agent(agentUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"riskClass\":\"MEDIUM\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REQUIREMENTS_REVIEW"));
        for (String code : List.of("RESPONSIBILITY", "EXPLAINABILITY", "HUMAN_OVERSIGHT")) {
            mvc.perform(patch(BASE + "/" + aiId + "/requirements/" + code).with(agent(agentUid))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"COMPLIANT\",\"comment\":\"Reviewed\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLIANT"));
        }
        mvc.perform(post(BASE + "/" + aiId + "/publish").with(agent(agentUid))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/ai-grc/registry").with(researcher(researcherUid)).param("q", "RadioAssist").param("riskClass", "MEDIUM"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].aiId").value(aiId.toString()));
        mvc.perform(get("/api/v1/ai-grc/registry/stats").with(agent(agentUid)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.registeredAis").value(1))
                .andExpect(jsonPath("$.mediumRisk").value(1)).andExpect(jsonPath("$.publicSectorAis").value(1));
    }

    @Test
    void integrationLookupAllowsOwnerAndAgentsButHidesOtherOwnersAndAutoClass() throws Exception {
        UUID aiId = responseAiId(mvc.perform(post(BASE).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content(completeBody()))
                .andExpect(status().isCreated()).andReturn());
        mvc.perform(get(BASE + "/" + aiId).with(researcher(researcherUid)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.aiId").value(aiId.toString()))
                .andExpect(jsonPath("$.status").value("PRE_CLASSIFIED"))
                .andExpect(jsonPath("$.riskClass").doesNotExist())
                .andExpect(jsonPath("$.certificationRequired").value(false));
        mvc.perform(get(BASE + "/" + aiId).with(researcher("other-" + UUID.randomUUID())))
                .andExpect(status().isNotFound());
        mvc.perform(get(BASE + "/" + aiId).with(agent("agent-" + UUID.randomUUID())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.riskClass").doesNotExist());
    }

    @Test
    void expiryAbandonsOnceAndCreatesOwnerNotification() throws Exception {
        UUID id = responseAiId(mvc.perform(post(BASE).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"publicSector\":true}"))
                .andExpect(status().isCreated()).andReturn());
        jdbcTemplate.update("update ai_system set incomplete_deadline = now() - interval '1 minute' where id = ?", id);
        expiryJob.expireDeclarations();
        expiryJob.expireDeclarations();
        assertThat(aiSystemRepository.findById(id).orElseThrow().getStatus()).isEqualTo(AiSystemStatus.ABANDONED);
        assertThat(auditEventRepository.findAllByEntityTypeAndEntityIdOrderByOccurredAtAsc("AI_SYSTEM", id))
                .extracting(e -> e.getAction()).contains("DECLARATION_EXPIRED");
        assertThat(notificationRepository.findAllByRecipientUidOrderByCreatedAtDesc(researcherUid))
                .filteredOn(n -> id.equals(n.getAiSystemId())).hasSize(2);
    }

    @Test
    void notificationReadIsRestrictedToRecipient() throws Exception {
        UUID id = responseAiId(mvc.perform(post(BASE).with(researcher(researcherUid))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"publicSector\":true}"))
                .andExpect(status().isCreated()).andReturn());
        var notification = notificationRepository.findAllByRecipientUidOrderByCreatedAtDesc(researcherUid).stream()
                .filter(n -> id.equals(n.getAiSystemId())).findFirst().orElseThrow();
        mvc.perform(get("/api/v1/ai-grc/notifications").with(researcher(researcherUid)).param("unread", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(notification.getId().toString()));
        mvc.perform(post("/api/v1/ai-grc/notifications/" + notification.getId() + "/read").with(researcher("intruder")))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/ai-grc/notifications/" + notification.getId() + "/read").with(researcher(researcherUid)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.readAt").isNotEmpty());
    }

    @Test
    void generatedOpenApiSpecDocumentsS2Lookup() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("MS AI GRC API"))
                .andExpect(jsonPath("$.paths['/api/v1/ai-grc/ai-systems/{id}'].get").exists())
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"));
    }

    private RequestPostProcessor researcher(String uid) {
        return jwt().jwt(token -> token.claim("uid", uid).claim("roles", List.of("CHERCHEUR")))
                .authorities(new SimpleGrantedAuthority("ROLE_CHERCHEUR"));
    }

    private RequestPostProcessor agent(String uid) {
        return jwt().jwt(token -> token.claim("uid", uid).claim("roles", List.of("AGENT_AGENCE")))
                .authorities(new SimpleGrantedAuthority("ROLE_AGENT_AGENCE"));
    }

    private UUID responseAiId(MvcResult result) throws Exception {
        JsonNode response = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(response.get("aiId").asText());
    }

    private static String completeBody() {
        return "{\"name\":\"RadioAssist\",\"version\":\"1.2.0\",\"organization\":\"Lab X\","
                + "\"publicSector\":true,\"intendedUse\":\"Support radiology review\","
                + "\"trainingDataSource\":\"Fictional dataset\",\"questionnaire\":{"
                + "\"influencesClinicalDecision\":true,\"humanOversight\":true,\"patientImpact\":\"LOW\"}}";
    }

    private static String completePatchBody() {
        return "{\"name\":\"RadioAssist\",\"organization\":\"Lab X\","
                + "\"intendedUse\":\"Support radiology review\",\"questionnaire\":{"
                + "\"influencesClinicalDecision\":true,\"humanOversight\":true,\"patientImpact\":\"LOW\"}}";
    }
}
