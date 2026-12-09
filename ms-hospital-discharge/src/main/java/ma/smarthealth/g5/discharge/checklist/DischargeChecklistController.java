package ma.smarthealth.g5.discharge.checklist;

import java.util.*;
import java.util.stream.Collectors;
import ma.smarthealth.g5.discharge.checklist.ChecklistModels.*;
import ma.smarthealth.g5.discharge.domain.DischargeStep;
import ma.smarthealth.g5.discharge.mapper.DischargeWorkflowMapper;
import ma.smarthealth.g5.discharge.repository.*;
import ma.smarthealth.g5.discharge.security.CurrentUserProvider;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/discharge")
public class DischargeChecklistController {
    private final DischargeChecklistService checklist;
    private final CurrentUserProvider users;
    private final DischargeWorkflowRepository workflows;
    private final DischargeStepRepository steps;
    private final DischargeWorkflowMapper mapper;
    public DischargeChecklistController(DischargeChecklistService checklist,CurrentUserProvider users,
            DischargeWorkflowRepository workflows,DischargeStepRepository steps,DischargeWorkflowMapper mapper) {
        this.checklist=checklist;this.users=users;this.workflows=workflows;this.steps=steps;this.mapper=mapper;
    }
    @GetMapping("/{id}/checklist") public Checklist get(@PathVariable long id) { return checklist.evaluate(id); }
    @GetMapping("/my/summary") @Transactional(readOnly=true)
    public Page<ListItem> mine(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        var user=users.requireDoctor();
        if(page<0 || size<1 || size>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid pagination");
        var workflowsPage=workflows.findByDoctorInpeAndHospitalId(user.doctorInpe(),user.hospitalId(),PageRequest.of(page,size,Sort.by(Sort.Direction.DESC,"createdAt","id")));
        var ids=workflowsPage.getContent().stream().map(w->w.getId()).toList();
        Map<Long,List<DischargeStep>> grouped=ids.isEmpty()?Map.of():steps.findAllByDischarge_IdIn(ids).stream().collect(Collectors.groupingBy(s->s.getDischarge().getId()));
        return workflowsPage.map(w->new ListItem(mapper.toResponse(w),checklist.summarize(grouped.getOrDefault(w.getId(),List.of()))));
    }
}
