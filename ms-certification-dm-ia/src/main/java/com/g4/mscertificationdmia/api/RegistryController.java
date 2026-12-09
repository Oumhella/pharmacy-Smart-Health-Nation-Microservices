package com.g4.mscertificationdmia.api;

import com.g4.mscertificationdmia.api.dto.DossierResponse;
import com.g4.mscertificationdmia.api.dto.PageResponse;
import com.g4.mscertificationdmia.api.dto.RegistryItemResponse;
import com.g4.mscertificationdmia.domain.RegistryStatus;
import com.g4.mscertificationdmia.domain.RiskClass;
import com.g4.mscertificationdmia.service.RecertificationService;
import com.g4.mscertificationdmia.service.RegistryService;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Public registry (no token) and manual re-certification (spec 7.2). */
@RestController
@Validated
@RequestMapping("/api/v1/certification")
public class RegistryController {

    private final RegistryService registry;
    private final RecertificationService recertification;

    public RegistryController(RegistryService registry, RecertificationService recertification) {
        this.registry = registry;
        this.recertification = recertification;
    }

    @GetMapping("/public/registry")
    public PageResponse<RegistryItemResponse> search(@RequestParam(required = false) @Size(max = 100) String q,
                                                     @RequestParam(required = false) RegistryStatus status,
                                                     @RequestParam(required = false) RiskClass riskClass,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(registry.search(q, status, riskClass, page, size), RegistryItemResponse::from);
    }

    @GetMapping("/public/registry/{aiId}")
    public RegistryItemResponse get(@PathVariable String aiId) {
        return RegistryItemResponse.from(registry.get(aiId));
    }

    /** Starts a re-certification now (also the only way out of a suspension). 202 with the new dossier. */
    @PostMapping("/registry/{aiId}/recertification")
    @PreAuthorize("hasAnyRole('AGENT_AGENCE','MEMBRE_COMITE')")
    public ResponseEntity<DossierResponse> recertify(@PathVariable String aiId) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(DossierResponse.from(recertification.startManual(aiId)));
    }
}
