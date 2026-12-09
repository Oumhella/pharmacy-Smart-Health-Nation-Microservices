package com.g4.mscertificationdmia.api;

import com.g4.mscertificationdmia.api.dto.PageResponse;
import com.g4.mscertificationdmia.api.dto.ResolutionRequest;
import com.g4.mscertificationdmia.api.dto.SuspensionCaseResponse;
import com.g4.mscertificationdmia.domain.SuspensionStatus;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.service.SuspensionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/** Suspension cases opened by M2, reviewed by the committee (spec 4.4, 7.2). */
@RestController
@RequestMapping("/api/v1/certification/suspension-cases")
public class SuspensionController {

    private final SuspensionService service;

    public SuspensionController(SuspensionService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasRole('MEMBRE_COMITE')")
    public PageResponse<SuspensionCaseResponse> list(@RequestParam(required = false) SuspensionStatus status,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(service.list(status, page, size), SuspensionCaseResponse::summary);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('MEMBRE_COMITE')")
    public SuspensionCaseResponse get(@PathVariable UUID id) {
        return SuspensionCaseResponse.from(service.get(id));
    }

    @PostMapping("/{id}/resolution")
    @PreAuthorize("hasRole('MEMBRE_COMITE')")
    public SuspensionCaseResponse resolve(@PathVariable UUID id, @Valid @RequestBody ResolutionRequest request) {
        return SuspensionCaseResponse.from(service.resolve(id, request.outcome(), request.justification(),
                CurrentUser.current()));
    }

    /** Relaunches the deliveries to S3 that ended in ECHEC (202). */
    @PostMapping("/{id}/s3-deliveries/retry")
    @PreAuthorize("hasAnyRole('AGENT_AGENCE','MEMBRE_COMITE')")
    public ResponseEntity<Map<String, Integer>> retryDeliveries(@PathVariable UUID id) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("requeued", service.requeueFailedDeliveries(id)));
    }
}
