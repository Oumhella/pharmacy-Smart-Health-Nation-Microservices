package com.g3.msrecherche.controller;

import com.g3.msrecherche.service.RegistreService;
import com.g3.msrecherche.dto.RegistryResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Responsable : Personne 3.
 * Endpoints prévus :
 *   GET /api/v1/recherche/registres?pathologie=...  consulter un registre
 */
@RestController
@RequestMapping("/api/v1/recherche/registres")
@PreAuthorize("hasRole('CHERCHEUR')")
public class RegistreController {

    private final RegistreService service;

    public RegistreController(RegistreService service) {
        this.service = service;
    }

    @GetMapping
    public RegistryResponse consulter(
            @RequestParam String pathologie,
            Authentication authentication) {
        return service.consulterRegistre(pathologie, authentication);
    }
}
