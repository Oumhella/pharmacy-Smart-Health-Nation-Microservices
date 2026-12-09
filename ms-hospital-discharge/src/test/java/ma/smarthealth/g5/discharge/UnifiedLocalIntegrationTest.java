package ma.smarthealth.g5.discharge;

import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.repository.DischargeWorkflowRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "discharge.auth.mode=mock")
@AutoConfigureMockMvc
@ActiveProfiles("local")
class UnifiedLocalIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired DischargeWorkflowRepository workflows;

    @Test void doctorCreatesWorkflowAndReceptionistCanReadButNotConfirmBeforeValidation() throws Exception {
        mvc.perform(post("/api/v1/discharge").header("X-Local-Role", "MEDECIN")
                .contentType(MediaType.APPLICATION_JSON).content("{\"encounterId\":\"ENC-001\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.workflow.status").value("PREPARING"))
                .andExpect(jsonPath("$.steps.length()").value(4));
        var workflow = workflows.findByEncounterId("ENC-001").orElseThrow();
        mvc.perform(get("/api/v1/discharge/{id}", workflow.getId()).header("X-Local-Role", "MEDECIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.steps.length()").value(4));
        mvc.perform(get("/api/reception/discharges/{id}", workflow.getId()).header("X-Active-Hospital", "HOSP-001"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.workflow.status").value("PREPARING"));
        mvc.perform(post("/api/reception/discharges/{id}/confirm-departure", workflow.getId()).header("X-Local-Role", "MEDECIN"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/reception/discharges/{id}/confirm-departure", workflow.getId()).header("X-Active-Hospital", "HOSP-001"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/api/v1/discharge").contentType(MediaType.APPLICATION_JSON).content("{\"encounterId\":\"ENC-001\"}"))
                .andExpect(status().isForbidden());
    }

    @Test void invoiceResponseKeepsGeneratedWhileWorkflowPersistsCreated() throws Exception {
        var workflow = workflows.findByEncounterId("ENC-DEMO-001").orElseThrow();
        mvc.perform(post("/api/reception/discharges/{id}/invoice", workflow.getId()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("GENERATED"));
        assertThat(workflows.findById(workflow.getId()).orElseThrow().getInvoiceStatus()).isEqualTo(InvoiceStatus.CREATED);
        mvc.perform(get("/api/reception/discharges")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.encounterId == 'ENC-DEMO-001')].invoiceStatus").value(org.hamcrest.Matchers.hasItem("GENERATED")));
    }
}
