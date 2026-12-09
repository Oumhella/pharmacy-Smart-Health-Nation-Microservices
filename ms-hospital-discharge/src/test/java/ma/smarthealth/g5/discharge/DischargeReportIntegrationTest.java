package ma.smarthealth.g5.discharge;

import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "discharge.auth.mode=mock")
@AutoConfigureMockMvc
@ActiveProfiles("local")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = "spring.datasource.url=jdbc:h2:mem:discharge_report_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
class DischargeReportIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired DischargeWorkflowRepository workflows;
    @Autowired DischargeStepRepository steps;
    @Autowired DischargeEventRepository events;
    private static final String DOCTOR = "MEDECIN";
    private static final String DRAFT = "{\"admissionReason\":\"Motif fictif\"}";
    private static final String VALID = "{\"admissionReason\":\"Motif fictif\",\"mainDiagnosis\":\"Diagnostic fictif\",\"clinicalEvolution\":\"Évolution fictive\",\"dischargeCondition\":\"Stable\",\"conclusion\":\"Conclusion fictive\"}";

    @Test void reportLifecycleAndAccessControls() throws Exception {
        mvc.perform(post("/api/v1/discharge").header("X-Local-Role",DOCTOR).contentType(MediaType.APPLICATION_JSON).content("{\"encounterId\":\"ENC-001\"}"))
                .andExpect(status().isCreated());
        var w = workflows.findByEncounterId("ENC-001").orElseThrow(); long id = w.getId();
        String url = "/api/v1/discharge/" + id + "/report";
        mvc.perform(get(url).header("X-Local-Role",DOCTOR)).andExpect(status().isOk())
                .andExpect(jsonPath("$.draftExists").value(false)).andExpect(jsonPath("$.content.admissionReason").value("Motif fictif de test"));
        mvc.perform(put(url).header("X-Local-Role",DOCTOR).contentType(MediaType.APPLICATION_JSON).content(DRAFT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.completed").value(false));
        mvc.perform(get(url).header("X-Local-Role",DOCTOR)).andExpect(jsonPath("$.content.admissionReason").value("Motif fictif"));
        mvc.perform(post(url+"/complete").header("X-Local-Role",DOCTOR)).andExpect(status().isBadRequest());
        mvc.perform(put(url).header("X-Local-Role",DOCTOR).contentType(MediaType.APPLICATION_JSON).content(VALID)).andExpect(status().isOk());
        mvc.perform(post(url+"/complete").header("X-Local-Role",DOCTOR)).andExpect(status().isOk()).andExpect(jsonPath("$.completed").value(true));
        mvc.perform(post(url+"/complete").header("X-Local-Role",DOCTOR)).andExpect(status().isOk());
        assertThat(events.findByDischargeIdOrderByCreatedAtDesc(id).stream().filter(e -> e.getEventType().equals("REPORT_COMPLETED"))).hasSize(1);
        assertThat(events.findByDischargeIdOrderByCreatedAtDesc(id)).allMatch(e -> e.getDetails() == null || !e.getDetails().contains("Diagnostic fictif"));
        var report = steps.findByDischarge_IdAndStepType(id, DischargeStepType.REPORT).orElseThrow();
        assertThat(report.getStatus()).isEqualTo(DischargeStepStatus.COMPLETED);
        assertThat(report.getCompletedBy()).isEqualTo("DOC-LOCAL-001"); assertThat(report.getCompletedAt()).isNotNull();
        assertThat(workflows.findById(id).orElseThrow().getStatus()).isEqualTo(DischargeStatus.PREPARING);
        assertThat(steps.findAllByDischarge_Id(id).stream().filter(s -> s.getStepType()!=DischargeStepType.REPORT)).allMatch(s -> s.getStatus()==DischargeStepStatus.PENDING);
        mvc.perform(get(url)).andExpect(status().isForbidden());
        mvc.perform(put(url).contentType(MediaType.APPLICATION_JSON).content(DRAFT)).andExpect(status().isForbidden());
        mvc.perform(get(url).header("X-Local-Role",DOCTOR).header("X-Active-Hospital","HOSP-002")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/discharge/999999/report").header("X-Local-Role",DOCTOR)).andExpect(status().isNotFound());
        mvc.perform(put(url).header("X-Local-Role",DOCTOR).contentType(MediaType.APPLICATION_JSON).content(DRAFT)).andExpect(status().isOk()).andExpect(jsonPath("$.completed").value(false));
        assertThat(steps.findByDischarge_IdAndStepType(id,DischargeStepType.REPORT).orElseThrow().getCompletedAt()).isNull();
        w=workflows.findById(id).orElseThrow(); w.setMedicalValidatedAt(java.time.Instant.now()); workflows.saveAndFlush(w);
        mvc.perform(put(url).header("X-Local-Role",DOCTOR).contentType(MediaType.APPLICATION_JSON).content(VALID)).andExpect(status().isConflict());
    }
}
