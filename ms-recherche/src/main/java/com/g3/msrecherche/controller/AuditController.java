package com.g3.msrecherche.controller;

import com.g3.msrecherche.service.AuditService;
import com.g3.msrecherche.dto.AuditEntryResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Responsable : Personne 3.
 * Endpoints prévus :
 *   GET /api/v1/recherche/audit  consulter le journal d'audit (permissions à confirmer)
 */
@RestController
@RequestMapping("/api/v1/recherche/audit")
@PreAuthorize("hasAnyRole('COMITE_RECHERCHE', 'SUPER_ADMIN')")
public class AuditController {

    private final AuditService service;

    public AuditController(AuditService service) {
        this.service = service;
    }

    @GetMapping
    public Page<AuditEntryResponse> consulter(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            Authentication authentication) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("page doit être >= 0 et size doit être compris entre 1 et 100.");
        }
        service.tracer(
                authentication,
                "CONSULTATION_AUDIT",
                "/api/v1/recherche/audit",
                "page=" + page + ";size=" + size);
        return service.consulterJournal(PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "dateAction")));
    }
}
