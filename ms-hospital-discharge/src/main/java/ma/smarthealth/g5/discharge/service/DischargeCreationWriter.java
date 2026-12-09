package ma.smarthealth.g5.discharge.service;

import ma.smarthealth.g5.discharge.client.g4.dto.G4EncounterDto;
import ma.smarthealth.g5.discharge.domain.DischargeStepType;
import ma.smarthealth.g5.discharge.dto.response.DischargeDetailsResponse;
import ma.smarthealth.g5.discharge.domain.*;
import ma.smarthealth.g5.discharge.mapper.*;
import ma.smarthealth.g5.discharge.repository.*;
import ma.smarthealth.g5.discharge.security.CurrentUserContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.Arrays;

@Component
public class DischargeCreationWriter {
    private final DischargeWorkflowRepository workflows;
    private final DischargeStepRepository steps;
    private final DischargeEventRepository events;
    private final DischargeWorkflowMapper workflowMapper;
    private final DischargeStepMapper stepMapper;
    public DischargeCreationWriter(DischargeWorkflowRepository workflows, DischargeStepRepository steps,
            DischargeEventRepository events, DischargeWorkflowMapper workflowMapper, DischargeStepMapper stepMapper) {
        this.workflows = workflows; this.steps = steps; this.events = events;
        this.workflowMapper = workflowMapper; this.stepMapper = stepMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public DischargeDetailsResponse create(G4EncounterDto encounter, CurrentUserContext user) {
        DischargeWorkflow workflow = new DischargeWorkflow();
        workflow.setPatientIns(encounter.patientIns()); workflow.setEncounterId(encounter.encounterId());
        workflow.setDoctorInpe(user.doctorInpe()); workflow.setHospitalId(user.hospitalId());
        DischargeWorkflow saved = workflows.saveAndFlush(workflow);
        var newSteps = Arrays.stream(DischargeStepType.values()).map(type -> {
            DischargeStep step = new DischargeStep(); step.setDischarge(saved); step.setStepType(type); return step;
        }).toList();
        var savedSteps = steps.saveAllAndFlush(newSteps);
        DischargeEvent event = new DischargeEvent(); event.setDischarge(saved);
        event.setEventType("WORKFLOW_CREATED"); event.setActorId(user.userId());
        events.saveAndFlush(event);
        return new DischargeDetailsResponse(workflowMapper.toResponse(saved), stepMapper.toResponseList(savedSteps));
    }
}
