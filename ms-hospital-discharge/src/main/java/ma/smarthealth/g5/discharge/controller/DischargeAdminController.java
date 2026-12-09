package ma.smarthealth.g5.discharge.controller;

import jakarta.servlet.http.HttpServletRequest;
import ma.smarthealth.g5.discharge.domain.DischargeStatus;
import ma.smarthealth.g5.discharge.dto.DepartureConfirmationResponse;
import ma.smarthealth.g5.discharge.dto.DischargeDetailsDto;
import ma.smarthealth.g5.discharge.dto.DischargeSummaryDto;
import ma.smarthealth.g5.discharge.security.ReceptionistContext;
import ma.smarthealth.g5.discharge.security.ReceptionistContextProvider;
import ma.smarthealth.g5.discharge.service.DischargeReceptionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/reception/discharges")
public class DischargeAdminController {

    private final DischargeReceptionService dischargeReceptionService;
    private final ReceptionistContextProvider contextProvider;

    public DischargeAdminController(
        DischargeReceptionService dischargeReceptionService,
        ReceptionistContextProvider contextProvider
    ) {
        this.dischargeReceptionService = dischargeReceptionService;
        this.contextProvider = contextProvider;
    }

    @GetMapping
    public List<DischargeSummaryDto> listDischarges(
        @RequestParam(required = false) DischargeStatus status,
        HttpServletRequest request
    ) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        return dischargeReceptionService.listDischarges(ctx, status);
    }

    @GetMapping("/{id}")
    public DischargeDetailsDto getDischargeDetails(@PathVariable Long id, HttpServletRequest request) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        return dischargeReceptionService.getDetails(id, ctx);
    }

    @PostMapping("/{id}/confirm-departure")
    public DepartureConfirmationResponse confirmDeparture(@PathVariable Long id, HttpServletRequest request) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        return dischargeReceptionService.confirmDeparture(id, ctx);
    }
}
