package ma.healthnation.pharmacy.controller;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import ma.healthnation.pharmacy.dto.PharmacovigilanceReportRequest;
import ma.healthnation.pharmacy.dto.PharmacovigilanceReportResponse;
import ma.healthnation.pharmacy.service.PharmacovigilanceReportService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/sentinel/pharmacovigilance/reports")
public class PharmacovigilanceReportController {
    private final PharmacovigilanceReportService service;

    public PharmacovigilanceReportController(PharmacovigilanceReportService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<PharmacovigilanceReportResponse> report(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = PharmacyActorContextResolver.OFFICE_HEADER, required = false) String office,
            @Valid @RequestBody PharmacovigilanceReportRequest request) {
        var response = service.report(jwt, office, request);
        return ResponseEntity.created(URI.create("/api/v1/sentinel/pharmacovigilance/reports/" + response.id()))
                .body(response);
    }

    @GetMapping
    public List<PharmacovigilanceReportResponse> listOwn(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = PharmacyActorContextResolver.OFFICE_HEADER, required = false) String office,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return service.listOwn(jwt, office, limit);
    }

    @GetMapping("/{id}")
    public PharmacovigilanceReportResponse getOwn(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = PharmacyActorContextResolver.OFFICE_HEADER, required = false) String office,
            @PathVariable UUID id) {
        return service.getOwn(jwt, office, id);
    }

    @PostMapping("/{id}/retry")
    public PharmacovigilanceReportResponse retryOwn(@AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = PharmacyActorContextResolver.OFFICE_HEADER, required = false) String office,
            @PathVariable UUID id) {
        return service.retryOwn(jwt, office, id);
    }
}
