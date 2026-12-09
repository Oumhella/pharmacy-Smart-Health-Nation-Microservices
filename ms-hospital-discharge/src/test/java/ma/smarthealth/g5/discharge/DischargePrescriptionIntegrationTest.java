package ma.smarthealth.g5.discharge;

import ma.smarthealth.g5.discharge.domain.*;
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
@TestPropertySource(properties="spring.datasource.url=jdbc:h2:mem:prescription_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
class DischargePrescriptionIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired DischargeWorkflowRepository workflows;
    @Autowired DischargeStepRepository steps;
    @Autowired DischargeEventRepository events;
    private static final String MED="{\"id\":\"a\",\"medicationName\":\"TEST_MED\",\"dosage\":\"TEST_DOSE\",\"dose\":\"1\",\"frequency\":\"quotidien\",\"route\":\"orale\",\"duration\":\"5 jours\"}";
    private static final String VALID="{\"prescriptionRequired\":true,\"medications\":["+MED+","+MED.replace("\"a\"","\"b\"")+"]}";
    private static final String INCOMPLETE="{\"prescriptionRequired\":true,\"medications\":[{\"medicationName\":\"TEST_MED\"}]}";
    @Test void lifecycleAndSecurity() throws Exception {
        mvc.perform(post("/api/v1/discharge").header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content("{\"encounterId\":\"ENC-001\"}")).andExpect(status().isCreated());
        long id=workflows.findByEncounterId("ENC-001").orElseThrow().getId(); String url="/api/v1/discharge/"+id+"/prescription";
        mvc.perform(get(url).header("X-Local-Role","MEDECIN")).andExpect(status().isOk()).andExpect(jsonPath("$.draftExists").value(false)).andExpect(jsonPath("$.referenceTreatments[0]").exists());
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content(INCOMPLETE)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        mvc.perform(post(url+"/complete").header("X-Local-Role","MEDECIN")).andExpect(status().isBadRequest());
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content(VALID)).andExpect(status().isOk()).andExpect(jsonPath("$.content.medications.length()").value(2));
        mvc.perform(get(url).header("X-Local-Role","MEDECIN")).andExpect(jsonPath("$.content.medications[0].medicationName").value("TEST_MED"));
        mvc.perform(post(url+"/complete").header("X-Local-Role","MEDECIN")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        mvc.perform(post(url+"/complete").header("X-Local-Role","MEDECIN")).andExpect(status().isOk());
        assertThat(events.findByDischargeIdOrderByCreatedAtDesc(id).stream().filter(e->e.getEventType().equals("PRESCRIPTION_COMPLETED"))).hasSize(1);
        mvc.perform(post(url+"/not-applicable").header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content("{\"justification\":\"\"}")).andExpect(status().isBadRequest());
        mvc.perform(post(url+"/not-applicable").header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content("{\"justification\":\"TEST_JUSTIFICATION\"}")).andExpect(status().isConflict());
        mvc.perform(post(url+"/not-applicable").header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content("{\"justification\":\"TEST_JUSTIFICATION\",\"confirmReplacement\":true}")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NOT_APPLICABLE")).andExpect(jsonPath("$.content.medications.length()").value(0));
        mvc.perform(post(url+"/not-applicable").header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content("{\"justification\":\"TEST_JUSTIFICATION\"}")).andExpect(status().isOk());
        assertThat(events.findByDischargeIdOrderByCreatedAtDesc(id).stream().filter(e->e.getEventType().equals("PRESCRIPTION_NOT_APPLICABLE"))).hasSize(1);
        var step=steps.findByDischarge_IdAndStepType(id,DischargeStepType.PRESCRIPTION).orElseThrow(); assertThat(step.getCompletedAt()).isNotNull(); assertThat(step.getCompletedBy()).isEqualTo("DOC-LOCAL-001");
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content(INCOMPLETE)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        step=steps.findByDischarge_IdAndStepType(id,DischargeStepType.PRESCRIPTION).orElseThrow(); assertThat(step.getCompletedAt()).isNull();
        assertThat(workflows.findById(id).orElseThrow().getStatus()).isEqualTo(DischargeStatus.PREPARING);
        assertThat(steps.findAllByDischarge_Id(id).stream().filter(s->s.getStepType()!=DischargeStepType.PRESCRIPTION)).allMatch(s->s.getStatus()==DischargeStepStatus.PENDING);
        assertThat(events.findByDischargeIdOrderByCreatedAtDesc(id)).allMatch(e->e.getDetails()==null || (!e.getDetails().contains("TEST_MED") && !e.getDetails().contains("TEST_JUSTIFICATION")));
        mvc.perform(get(url)).andExpect(status().isForbidden());
        mvc.perform(post(url+"/complete")).andExpect(status().isForbidden());
        mvc.perform(post(url+"/not-applicable").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
        mvc.perform(get(url).header("X-Local-Role","MEDECIN").header("X-Active-Hospital","HOSP-002")).andExpect(status().isForbidden());
        var w=workflows.findById(id).orElseThrow();w.setMedicalValidatedAt(java.time.Instant.now());workflows.saveAndFlush(w);
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content(VALID)).andExpect(status().isConflict());
    }
}
