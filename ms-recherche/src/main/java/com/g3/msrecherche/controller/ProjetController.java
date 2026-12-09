package com.g3.msrecherche.controller;

import com.g3.msrecherche.dto.projet.CreerProjetRequest;
import com.g3.msrecherche.dto.projet.PageResponse;
import com.g3.msrecherche.dto.projet.ProjetDetailResponse;
import com.g3.msrecherche.dto.projet.ProjetResumeResponse;
import com.g3.msrecherche.dto.projet.StatistiquesProjetResponse;
import com.g3.msrecherche.entity.StatutProjet;
import com.g3.msrecherche.security.CurrentUser;
import com.g3.msrecherche.service.ProjetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Responsable : Personne 1.
 * Espace Chercheur — dépôt et suivi de ses propres projets.
 * Endpoints :
 *   POST /api/v1/recherche/projects            déposer un projet (statut SOUMIS)
 *   GET  /api/v1/recherche/projects            mes projets (paginé, filtre par statut)
 *   GET  /api/v1/recherche/projects/stats      compteurs par statut et derniers dépôts
 *   GET  /api/v1/recherche/projects/{id}       détail d'un de mes projets
 *   PUT  /api/v1/recherche/projects/{id}       modifier un projet (tant qu'il est SOUMIS)
 */
@RestController
@RequestMapping("/api/v1/recherche/projects")
@PreAuthorize("hasRole('CHERCHEUR')")
@Tag(name = "Projets (chercheur)", description = "Dépôt et suivi des projets par leur chercheur")
public class ProjetController {

    private final ProjetService service;
    private final CurrentUser currentUser;

    public ProjetController(ProjetService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Déposer un projet",
            description = "Crée un projet au statut SOUMIS pour le chercheur du jeton. "
                    + "Le chercheur et le statut ne viennent jamais du corps de la requête.")
    @ApiResponse(responseCode = "201", description = "Projet déposé")
    @ApiResponse(responseCode = "400", description = "Corps invalide (titre/description manquants, périmètre invalide)")
    public ProjetDetailResponse creer(@Valid @RequestBody CreerProjetRequest request) {
        return service.creerProjet(request, currentUser.id());
    }

    @GetMapping
    @Operation(summary = "Lister mes projets",
            description = "Projets du chercheur du jeton, du plus récent au plus ancien. "
                    + "Filtre facultatif par statut et pagination.")
    public PageResponse<ProjetResumeResponse> lister(
            @Parameter(description = "Filtre facultatif sur le statut")
            @RequestParam(name = "statut", required = false) StatutProjet statut,
            @RequestParam(name = "page", defaultValue = "1") int page,
            @RequestParam(name = "taille", defaultValue = "10") int taille) {
        return service.listerMesProjets(currentUser.id(), statut, page, taille);
    }

    @GetMapping("/stats")
    @Operation(summary = "Statistiques de l'accueil",
            description = "Nombre de mes projets par statut et mes derniers dépôts.")
    public StatistiquesProjetResponse statistiques() {
        return service.statistiques(currentUser.id());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulter un de mes projets",
            description = "Détail avec le périmètre et les décisions du comité. "
                    + "404 si le projet n'existe pas ou appartient à un autre chercheur.")
    @ApiResponse(responseCode = "200", description = "Détail du projet")
    @ApiResponse(responseCode = "404", description = "Projet introuvable")
    public ProjetDetailResponse detail(@PathVariable Long id) {
        return service.getProjet(id, currentUser.id());
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifier un de mes projets",
            description = "Autorisé uniquement tant que le projet est SOUMIS ; sinon 409 (périmètre figé).")
    @ApiResponse(responseCode = "200", description = "Projet modifié")
    @ApiResponse(responseCode = "400", description = "Corps invalide")
    @ApiResponse(responseCode = "404", description = "Projet introuvable")
    @ApiResponse(responseCode = "409", description = "Périmètre non modifiable (projet déjà transmis au comité)")
    public ProjetDetailResponse modifier(@PathVariable Long id,
                                         @Valid @RequestBody CreerProjetRequest request) {
        return service.modifierProjet(id, request, currentUser.id());
    }
}
