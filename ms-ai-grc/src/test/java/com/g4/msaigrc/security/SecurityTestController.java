package com.g4.msaigrc.security;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class SecurityTestController {
    private static final String SECURITY_PATH = "/api/v1/ai-grc/security-check";
    private final OwnershipGuard ownershipGuard;

    public SecurityTestController(OwnershipGuard ownershipGuard) {
        this.ownershipGuard = ownershipGuard;
    }

    @GetMapping(SECURITY_PATH)
    public Map<String, Boolean> securityCheck() {
        return Map.of("authenticated", true);
    }

    @GetMapping("/api/v1/ai-grc/ownership/{ownerUid}")
    public Map<String, Boolean> ownershipCheck(@PathVariable String ownerUid) {
        ownershipGuard.requireOwnerOrAgencyAgent(ownerUid);
        return Map.of("authorized", true);
    }
}
