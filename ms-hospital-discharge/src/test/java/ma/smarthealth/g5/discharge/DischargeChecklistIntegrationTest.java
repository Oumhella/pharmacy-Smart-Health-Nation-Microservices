package ma.smarthealth.g5.discharge;

import ma.smarthealth.g5.discharge.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "discharge.auth.mode=mock") @AutoConfigureMockMvc @ActiveProfiles("local")
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties="spring.datasource.url=jdbc:h2:mem:checklist_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
class DischargeChecklistIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired DischargeWorkflowRepository workflows;
    @Autowired DischargeEventRepository events;
    @Test void checklistIsAuthorizedReadOnlyAndSummaryIsScoped() throws Exception {
        mvc.perform(post("/api/v1/discharge").header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content("{\"encounterId\":\"ENC-001\"}")).andExpect(status().isCreated());
        var w=workflows.findByEncounterId("ENC-001").orElseThrow();long id=w.getId();long before=events.count();
        var result=mvc.perform(get("/api/v1/discharge/{id}/checklist",id).header("X-Local-Role","MEDECIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.progressPercentage").value(0))
                .andExpect(jsonPath("$.readyForMedicalDecision").value(false)).andExpect(jsonPath("$.blocked").value(false))
                .andExpect(jsonPath("$.prerequisites.length()").value(4)).andReturn();
        assertThat(result.getResponse().getContentAsString()).doesNotContain("Motif fictif de test","TEST-INS-001");
        assertThat(events.count()).isEqualTo(before);assertThat(workflows.findById(id).orElseThrow().getStatus()).isEqualTo(w.getStatus());
        mvc.perform(get("/api/v1/discharge/my/summary").header("X-Local-Role","MEDECIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].summary.progressPercentage").value(0))
                .andExpect(jsonPath("$.content[0].summary.verificationComplete").value(false));
        mvc.perform(get("/api/v1/discharge/{id}/checklist",id)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/discharge/{id}/checklist",id).header("X-Local-Role","MEDECIN").header("X-Active-Hospital","HOSP-002")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/discharge/999999/checklist").header("X-Local-Role","MEDECIN")).andExpect(status().isNotFound());
    }
}
