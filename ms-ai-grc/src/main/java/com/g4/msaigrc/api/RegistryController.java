package com.g4.msaigrc.api;

import com.g4.msaigrc.api.dto.RegistryItemResponse;
import com.g4.msaigrc.api.dto.RegistryStatsResponse;
import com.g4.msaigrc.domain.RiskClass;
import com.g4.msaigrc.service.DeclarationService;
import org.springframework.data.domain.Page;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@RestController
@RequestMapping("/api/v1/ai-grc/registry")
@SecurityRequirement(name = "bearerAuth")
public class RegistryController {
    private final DeclarationService service;
    public RegistryController(DeclarationService service) { this.service = service; }
    @GetMapping public Page<RegistryItemResponse> list(@RequestParam(required=false) String q,
            @RequestParam(required=false) RiskClass riskClass, @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="20") int size) { return service.registry(q,riskClass,page,size); }
    @GetMapping("/stats") public RegistryStatsResponse stats() { return service.registryStats(); }
}
