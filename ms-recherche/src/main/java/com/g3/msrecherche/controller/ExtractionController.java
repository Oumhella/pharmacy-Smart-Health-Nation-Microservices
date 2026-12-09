package com.g3.msrecherche.controller;

import com.g3.msrecherche.dto.extraction.ExtractionHistoriqueResponse;
import com.g3.msrecherche.dto.extraction.ExtractionRequest;
import com.g3.msrecherche.dto.extraction.ExtractionResponse;
import com.g3.msrecherche.dto.extraction.FormatExtraction;
import com.g3.msrecherche.security.PlatformRole;
import com.g3.msrecherche.service.ExtractionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * Extraction des données d'un projet accepté — Responsable : Personne 2 (reprise de la Personne 3).
 * Endpoints :
 *   POST /api/v1/recherche/projects/{id}/extractions          extraire un domaine (JSON ou CSV)
 *   GET  /api/v1/recherche/projects/{id}/extractions          historique des extractions du projet
 */
@RestController
@RequestMapping("/api/v1/recherche/projects")
@Tag(name = "Extraction", description = "Extraction des données d'un projet accepté, selon son périmètre validé")
public class ExtractionController {

    private static final String ROLE_COMITE = "ROLE_" + PlatformRole.COMITE_RECHERCHE.name();

    private final ExtractionService service;

    public ExtractionController(ExtractionService service) {
        this.service = service;
    }

    @PostMapping("/{id}/extractions")
    @PreAuthorize("hasRole('CHERCHEUR')")
    @Operation(summary = "Extraire les données d'un domaine",
            description = "Réservé au chercheur du projet, une fois le projet ACCEPTE. Applique le périmètre validé "
                    + "par le comité (jamais un périmètre envoyé par le client). Nombre de lignes limité : "
                    + "'tronquee' indique si d'autres lignes existent. format=CSV pour un fichier CSV.")
    @ApiResponse(responseCode = "200", description = "Données extraites")
    @ApiResponse(responseCode = "400", description = "Domaine manquant ou inconnu, format inconnu")
    @ApiResponse(responseCode = "403", description = "Projet d'un autre chercheur")
    @ApiResponse(responseCode = "404", description = "Projet introuvable")
    @ApiResponse(responseCode = "409", description = "Projet non accepté, périmètre absent ou domaine hors périmètre")
    @ApiResponse(responseCode = "503", description = "Entrepôt OMOP indisponible")
    public ResponseEntity<?> extraire(@PathVariable Long id,
                                      @Valid @RequestBody ExtractionRequest request,
                                      @Parameter(description = "JSON (défaut) ou CSV")
                                      @RequestParam(defaultValue = "JSON") FormatExtraction format,
                                      Authentication authentication) {
        ExtractionResponse extraction = service.extraire(id, request.domaine(), authentication.getName());
        if (format == FormatExtraction.JSON) {
            return ResponseEntity.ok(extraction);
        }
        String nomFichier = "projet-" + id + "-" + request.domaine().name().toLowerCase(Locale.ROOT)
                + "-extraction-" + extraction.extractionId() + ".csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + nomFichier + "\"")
                .header("X-Extraction-Tronquee", String.valueOf(extraction.tronquee()))
                .body(ExtractionCsv.ecrire(extraction));
    }

    @GetMapping("/{id}/extractions")
    @PreAuthorize("hasAnyRole('CHERCHEUR', 'COMITE_RECHERCHE')")
    @Operation(summary = "Historique des extractions d'un projet",
            description = "Qui a extrait quoi et quand (sans les données). Chercheur : ses projets ; comité : tous.")
    @ApiResponse(responseCode = "200", description = "Historique, le plus récent en premier")
    @ApiResponse(responseCode = "403", description = "Projet d'un autre chercheur")
    @ApiResponse(responseCode = "404", description = "Projet introuvable")
    public List<ExtractionHistoriqueResponse> historique(@PathVariable Long id, Authentication authentication) {
        boolean membreComite = authentication.getAuthorities().stream()
                .anyMatch(a -> ROLE_COMITE.equals(a.getAuthority()));
        return service.historique(id, authentication.getName(), membreComite);
    }
}
