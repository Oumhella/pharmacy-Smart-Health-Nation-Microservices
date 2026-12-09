package com.g4.msaigrc.security;

import com.g4.msaigrc.config.CorrelationIdFilter;
import com.g4.msaigrc.config.SecurityConfig;
import com.g4.msaigrc.web.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SecurityTestController.class)
@Import({SecurityConfig.class, CorrelationIdFilter.class, GlobalExceptionHandler.class, OwnershipGuard.class})
class SecurityWebTest {
    private static final String SECURITY_PATH = "/api/v1/ai-grc/security-check";

    @Autowired
    private MockMvc mvc;

    @Test
    void missingBearerTokenReturnsStructured401() throws Exception {
        mvc.perform(get(SECURITY_PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.path").value(SECURITY_PATH))
                .andExpect(jsonPath("$.correlation_id").isNotEmpty())
                .andExpect(header().exists(CorrelationIdFilter.HEADER_NAME));
    }

    @Test
    void malformedBearerTokenReturnsStructured401() throws Exception {
        mvc.perform(get(SECURITY_PATH).header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void unsupportedRoleReturnsStructured403() throws Exception {
        mvc.perform(get(SECURITY_PATH).with(jwt()
                        .jwt(token -> token.claim("uid", "admin-1"))
                        .authorities(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"))))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void researcherAndAgencyAgentRolesCanReachApi() throws Exception {
        mvc.perform(get(SECURITY_PATH).with(jwt()
                        .jwt(token -> token.claim("uid", "researcher-1"))
                        .authorities(new SimpleGrantedAuthority("ROLE_CHERCHEUR"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true));

        mvc.perform(get(SECURITY_PATH).with(jwt()
                        .jwt(token -> token.claim("uid", "agent-1"))
                        .authorities(new SimpleGrantedAuthority("ROLE_AGENT_AGENCE"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true));
    }

    @Test
    void ownershipGuardAllowsOwnerAndHidesOtherResearchersDeclaration() throws Exception {
        mvc.perform(get("/api/v1/ai-grc/ownership/researcher-1").with(jwt()
                        .jwt(token -> token.claim("uid", "researcher-1"))
                        .authorities(new SimpleGrantedAuthority("ROLE_CHERCHEUR"))))
                .andExpect(status().isOk());

        mvc.perform(get("/api/v1/ai-grc/ownership/researcher-2").with(jwt()
                        .jwt(token -> token.claim("uid", "researcher-1"))
                        .authorities(new SimpleGrantedAuthority("ROLE_CHERCHEUR"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("AI_SYSTEM_NOT_FOUND"));
    }

    @Test
    void ownershipGuardAllowsAgencyAgentToReadAnyDeclaration() throws Exception {
        mvc.perform(get("/api/v1/ai-grc/ownership/researcher-2").with(jwt()
                        .jwt(token -> token.claim("uid", "agent-1"))
                        .authorities(new SimpleGrantedAuthority("ROLE_AGENT_AGENCE"))))
                .andExpect(status().isOk());
    }
}
