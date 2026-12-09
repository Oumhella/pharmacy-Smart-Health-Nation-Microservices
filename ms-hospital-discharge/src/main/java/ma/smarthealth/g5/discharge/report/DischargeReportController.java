package ma.smarthealth.g5.discharge.report;

import jakarta.validation.Valid;
import ma.smarthealth.g5.discharge.dto.request.DischargeReportRequest;
import ma.smarthealth.g5.discharge.dto.response.DischargeReportResponse;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/discharge/{id}/report")
public class DischargeReportController {
    private final DischargeReportService reports;
    public DischargeReportController(DischargeReportService reports) { this.reports = reports; }
    @GetMapping public DischargeReportResponse get(@PathVariable long id) { return reports.get(id); }
    @PutMapping public DischargeReportResponse save(@PathVariable long id, @Valid @RequestBody DischargeReportRequest request) { return reports.save(id, request); }
    @PostMapping("/complete") public DischargeReportResponse complete(@PathVariable long id) { return reports.complete(id); }
}
