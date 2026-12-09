package com.g4.mscertificationdmia.api;

import com.g4.mscertificationdmia.domain.TestSet;
import com.g4.mscertificationdmia.security.JsonSecurityErrorHandler;
import com.g4.mscertificationdmia.security.RoleMapper;
import com.g4.mscertificationdmia.security.SecurityConfig;
import com.g4.mscertificationdmia.service.TestSetService;
import com.g4.mscertificationdmia.storage.StoredObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TestSetController.class)
@Import({SecurityConfig.class, RoleMapper.class, JsonSecurityErrorHandler.class, GlobalExceptionHandler.class})
class TestSetControllerTest {

    @Autowired private MockMvc mvc;

    @MockitoBean private TestSetService service;
    @MockitoBean private JwtDecoder jwtDecoder;

    @BeforeEach
    void stubTokens() {
        when(jwtDecoder.decode("agent-token")).thenReturn(Jwt.withTokenValue("agent-token")
                .header("alg", "RS256")
                .claim("uid", "agent-1")
                .claim("roles", List.of("AGENT_AGENCE"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build());
        when(jwtDecoder.decode("researcher-token")).thenReturn(Jwt.withTokenValue("researcher-token")
                .header("alg", "RS256")
                .claim("uid", "u-1042")
                .claim("roles", List.of("CHERCHEUR"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build());
        when(jwtDecoder.decode("committee-token")).thenReturn(Jwt.withTokenValue("committee-token")
                .header("alg", "RS256")
                .claim("uid", "com-1")
                .claim("roles", List.of("MEMBRE_COMITE_CERT"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build());
    }

    @Test
    void endpointsRequireAgentRole() throws Exception {
        mvc.perform(get("/api/v1/certification/test-sets"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        mvc.perform(get("/api/v1/certification/test-sets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer researcher-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        mvc.perform(get("/api/v1/certification/test-sets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer committee-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void uploadListAndRetireExposeMetadataOnlyAndNeverContent() throws Exception {
        UUID id = UUID.randomUUID();
        TestSet ts = TestSet.create(id, "TS-2026-03", "Cardiac benchmark", "classification", 2400,
                List.of("sex", "age_band"), new StoredObject("test-sets/" + id + "/data", "sha-xyz", 128L), "agent-1");

        when(service.upload(eq("TS-2026-03"), eq("Cardiac benchmark"), eq("classification"),
                eq(2400), eq(List.of("sex", "age_band")), any(), any()))
                .thenReturn(ts);
        when(service.list(false)).thenReturn(List.of(ts));

        var file = new MockMultipartFile(
                "file", "ts.csv", "text/csv", "id,label\n1,pos\n".getBytes(StandardCharsets.UTF_8));

        mvc.perform(multipart("/api/v1/certification/test-sets")
                        .file(file)
                        .param("name", "TS-2026-03")
                        .param("description", "Cardiac benchmark")
                        .param("taskType", "classification")
                        .param("recordCount", "2400")
                        .param("subgroupAttributes", "sex", "age_band")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer agent-token"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.name").value("TS-2026-03"))
                .andExpect(jsonPath("$.recordCount").value(2400))
                .andExpect(jsonPath("$.sha256").value("sha-xyz"))
                .andExpect(jsonPath("$.storageKey").doesNotExist());

        mvc.perform(get("/api/v1/certification/test-sets")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer agent-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id.toString()))
                .andExpect(jsonPath("$[0].subgroupAttributes[0]").value("sex"))
                .andExpect(jsonPath("$[0].storageKey").doesNotExist());

        ts.retire();
        when(service.retire(id)).thenReturn(ts);

        mvc.perform(post("/api/v1/certification/test-sets/{id}/retire", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer agent-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.retiredAt").isNotEmpty())
                .andExpect(jsonPath("$.storageKey").doesNotExist());

        // No endpoint exposes test set content
        mvc.perform(get("/api/v1/certification/test-sets/{id}/content", id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer agent-token"))
                .andExpect(status().isNotFound());
    }
}
