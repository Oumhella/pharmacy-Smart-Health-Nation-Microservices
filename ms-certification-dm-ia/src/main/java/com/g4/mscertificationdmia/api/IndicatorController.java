package com.g4.mscertificationdmia.api;

import com.g4.mscertificationdmia.service.IndicatorService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Agency indicators (spec 11.1) and the supervision endpoint collected hourly by the Health Data Hub. */
@RestController
@RequestMapping("/api/v1/certification")
public class IndicatorController {

    private final IndicatorService service;

    public IndicatorController(IndicatorService service) {
        this.service = service;
    }

    @GetMapping("/indicators")
    @PreAuthorize("hasAnyRole('AGENT_AGENCE','MEMBRE_COMITE')")
    public Map<String, Object> indicators() {
        return service.indicators();
    }

    /** Service token with scope stats.read (checked in SecurityConfig). Aggregates only. */
    @GetMapping("/stats")
    @PreAuthorize("hasAuthority('SCOPE_stats.read')")
    public Map<String, Object> stats() {
        return service.supervisionStats();
    }
}
