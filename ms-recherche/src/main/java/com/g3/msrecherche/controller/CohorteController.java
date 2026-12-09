package com.g3.msrecherche.controller;

import com.g3.msrecherche.dto.cohorte.StatistiquesCohorteResponse;
import com.g3.msrecherche.security.PlatformRole;
import com.g3.msrecherche.service.CohorteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Statistiques de cohorte — Responsable : Personne 2 (reprise de la Personne 3).
 * Endpoint :
 *   GET /api/v1/recherche/projects/{id}/cohort/stats  effectifs de la cohorte du projet
 */
@RestController
@RequestMapping("/api/v1/recherche/projects")
@PreAuthorize("hasAnyRole('CHERCHEUR', 'COMITE_RECHERCHE')")
@Tag(name = "Cohorte", description = "Effectifs de la cohorte d'un projet, calculés sur l'entrepôt OMOP")
public class CohorteController {

    private static final String ROLE_COMITE = "ROLE_" + PlatformRole.COMITE_RECHERCHE.name();

    private final CohorteService service;

    public CohorteController(CohorteService service) {
        this.service = service;
    }

    @GetMapping("/{id}/cohort/stats")
    @Operation(summary = "Statistiques de la cohorte",
            description = "Total et répartition par région, sexe et tranche d'âge des patients correspondant au "
                    + "périmètre structuré du projet. Chercheur : uniquement ses projets. Comité : tous les projets.")
    @ApiResponse(responseCode = "200", description = "Effectifs calculés")
    @ApiResponse(responseCode = "403", description = "Projet d'un autre chercheur")
    @ApiResponse(responseCode = "404", description = "Projet introuvable")
    @ApiResponse(responseCode = "409", description = "Périmètre structuré non renseigné")
    @ApiResponse(responseCode = "503", description = "Entrepôt OMOP indisponible")
    public StatistiquesCohorteResponse statistiques(@PathVariable Long id, Authentication authentication) {
        boolean membreComite = authentication.getAuthorities().stream()
                .anyMatch(a -> ROLE_COMITE.equals(a.getAuthority()));
        return service.statistiques(id, authentication.getName(), membreComite);
    }
}
