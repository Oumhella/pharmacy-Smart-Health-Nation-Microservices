package ma.smarthealth.g5.discharge.prescription;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/discharge/{id}/prescription")
public class DischargePrescriptionController {
    private final DischargePrescriptionService service;
    public DischargePrescriptionController(DischargePrescriptionService service) { this.service=service; }
    @GetMapping public PrescriptionResponse get(@PathVariable long id) { return service.get(id); }
    @PutMapping public PrescriptionResponse save(@PathVariable long id,@Valid @RequestBody PrescriptionDraftRequest request) { return service.save(id,request); }
    @PostMapping("/complete") public PrescriptionResponse complete(@PathVariable long id) { return service.complete(id); }
    @PostMapping("/not-applicable") public PrescriptionResponse notApplicable(@PathVariable long id,@Valid @RequestBody NotApplicable request) { return service.notApplicable(id,request.justification(),Boolean.TRUE.equals(request.confirmReplacement())); }
    public record NotApplicable(@Size(max=4000) String justification, Boolean confirmReplacement) {
        @Override public String toString() { return "NotApplicable[clinical content redacted]"; }
    }
}
