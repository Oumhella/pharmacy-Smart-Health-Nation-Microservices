package ma.smarthealth.g5.discharge.instructions;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/discharge/{id}/instructions")
public class DischargeInstructionsController {
    private final DischargeInstructionsService service;
    public DischargeInstructionsController(DischargeInstructionsService service) { this.service=service; }
    @GetMapping public InstructionsResponse get(@PathVariable long id) { return service.get(id); }
    @PutMapping public InstructionsResponse save(@PathVariable long id,@Valid @RequestBody InstructionsDraftRequest request) { return service.save(id,request); }
    @PostMapping("/complete") public InstructionsResponse complete(@PathVariable long id) { return service.complete(id); }
}
