package ma.smarthealth.g5.discharge;

import java.time.Instant;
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
@TestPropertySource(properties="spring.datasource.url=jdbc:h2:mem:instructions_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
class DischargeInstructionsIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired DischargeWorkflowRepository workflows;
    @Autowired DischargeStepRepository steps;
    @Autowired DischargeEventRepository events;
    private static final String INCOMPLETE="{\"generalRecommendations\":\"Consigne fictive\"}";
    private static final String WITH_FOLLOWUP="{\"generalRecommendations\":\"Consigne fictive\",\"warningSigns\":\"Alerte fictive\",\"complicationAction\":\"Conduite fictive\",\"followUpRequired\":true,\"followUpDepartment\":\"Service fictif\",\"followUpInstructions\":\"Dans deux semaines\"}";
    private static final String WITHOUT_FOLLOWUP="{\"generalRecommendations\":\"Consigne fictive\",\"warningSigns\":\"Alerte fictive\",\"complicationAction\":\"Conduite fictive\",\"followUpRequired\":false,\"noFollowUpJustification\":\"Justification fictive\"}";

    @Test void lifecycleValidationAndAuthorization() throws Exception {
        mvc.perform(post("/api/v1/discharge").header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content("{\"encounterId\":\"ENC-001\"}")).andExpect(status().isCreated());
        long id=workflows.findByEncounterId("ENC-001").orElseThrow().getId();String url="/api/v1/discharge/"+id+"/instructions";
        var report=steps.findByDischarge_IdAndStepType(id,DischargeStepType.REPORT).orElseThrow();report.setStatus(DischargeStepStatus.COMPLETED);steps.saveAndFlush(report);
        var rx=steps.findByDischarge_IdAndStepType(id,DischargeStepType.PRESCRIPTION).orElseThrow();rx.setStatus(DischargeStepStatus.NOT_APPLICABLE);steps.saveAndFlush(rx);
        mvc.perform(get(url).header("X-Local-Role","MEDECIN")).andExpect(status().isOk()).andExpect(jsonPath("$.draftExists").value(false));
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content(INCOMPLETE)).andExpect(status().isOk()).andExpect(jsonPath("$.completed").value(false));
        mvc.perform(get(url).header("X-Local-Role","MEDECIN")).andExpect(jsonPath("$.content.generalRecommendations").value("Consigne fictive"));
        mvc.perform(post(url+"/complete").header("X-Local-Role","MEDECIN")).andExpect(status().isBadRequest());
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content("{\"followUpRequired\":false,\"followUpDepartment\":\"Incohérent\"}")).andExpect(status().isBadRequest());
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content("{\"followUpRequired\":true,\"followUpDate\":\"2000-01-01\"}")).andExpect(status().isBadRequest());
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content(WITH_FOLLOWUP)).andExpect(status().isOk());
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        var gate=new java.util.concurrent.CountDownLatch(1);
        try {
            java.util.concurrent.Callable<Integer> request=()->{gate.await();return mvc.perform(post(url+"/complete").header("X-Local-Role","MEDECIN")).andReturn().getResponse().getStatus();};
            var first=pool.submit(request);var second=pool.submit(request);gate.countDown();
            assertThat(first.get()).isEqualTo(200);assertThat(second.get()).isEqualTo(200);
        } finally {pool.shutdownNow();}
        mvc.perform(get(url).header("X-Local-Role","MEDECIN")).andExpect(jsonPath("$.completed").value(true));
        mvc.perform(post(url+"/complete").header("X-Local-Role","MEDECIN")).andExpect(status().isOk());
        assertThat(events.findByDischargeIdOrderByCreatedAtDesc(id).stream().filter(e->e.getEventType().equals("INSTRUCTIONS_COMPLETED"))).hasSize(1);
        var step=steps.findByDischarge_IdAndStepType(id,DischargeStepType.INSTRUCTIONS).orElseThrow();assertThat(step.getStatus()).isEqualTo(DischargeStepStatus.COMPLETED);assertThat(step.getCompletedAt()).isNotNull();assertThat(step.getCompletedBy()).isEqualTo("DOC-LOCAL-001");
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content("{\"generalRecommendations\":\"Consigne fictive\",\"warningSigns\":\"Alerte fictive\",\"complicationAction\":\"Conduite fictive\",\"followUpRequired\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.completed").value(false));
        mvc.perform(post(url+"/complete").header("X-Local-Role","MEDECIN")).andExpect(status().isBadRequest());
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content(WITHOUT_FOLLOWUP)).andExpect(status().isOk());
        mvc.perform(post(url+"/complete").header("X-Local-Role","MEDECIN")).andExpect(status().isOk()).andExpect(jsonPath("$.completed").value(true));
        assertThat(workflows.findById(id).orElseThrow().getStatus()).isEqualTo(DischargeStatus.PREPARING);
        assertThat(steps.findByDischarge_IdAndStepType(id,DischargeStepType.REPORT).orElseThrow().getStatus()).isEqualTo(DischargeStepStatus.COMPLETED);
        assertThat(steps.findByDischarge_IdAndStepType(id,DischargeStepType.PRESCRIPTION).orElseThrow().getStatus()).isEqualTo(DischargeStepStatus.NOT_APPLICABLE);
        assertThat(events.findByDischargeIdOrderByCreatedAtDesc(id)).allMatch(e->e.getDetails()==null || !e.getDetails().contains("fictive"));
        mvc.perform(get(url)).andExpect(status().isForbidden());
        mvc.perform(post(url+"/complete")).andExpect(status().isForbidden());
        mvc.perform(get(url).header("X-Local-Role","MEDECIN").header("X-Active-Hospital","HOSP-002")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/discharge/999999/instructions").header("X-Local-Role","MEDECIN")).andExpect(status().isNotFound());
        var w=workflows.findById(id).orElseThrow();w.setMedicalValidatedAt(Instant.now());workflows.saveAndFlush(w);
        mvc.perform(put(url).header("X-Local-Role","MEDECIN").contentType(MediaType.APPLICATION_JSON).content(WITH_FOLLOWUP)).andExpect(status().isConflict());
    }
}
