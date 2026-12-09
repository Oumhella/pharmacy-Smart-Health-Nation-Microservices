package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.service.StatsService;
import com.g4.msmdpclinique.web.dto.ErrorResponse;
import com.g4.msmdpclinique.web.dto.StatsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Supervision endpoint pulled by G3's Hub. Non-FHIR; the scope gate is in {@code SecurityConfig}. */
@RestController
@Tag(name = "Supervision")
public class StatsController {

    /** Same content as {@code doc/payloads/stats.json}. */
    private static final String SAMPLE = """
            {
              "source": "dpi",
              "genere_le": "2026-12-05T10:00:00Z",
              "elements": [
                { "code": "consultations_total", "libelle": "Consultations enregistrées", "donnees": { "valeur": 128 } },
                { "code": "documents_crees_total", "libelle": "Documents créés", "donnees": { "valeur": 342 } },
                { "code": "ecritures_refusees", "libelle": "Écritures refusées", "donnees": { "valeur": 7 } }
              ]
            }
            """;

    private final StatsService stats;

    public StatsController(StatsService stats) {
        this.stats = stats;
    }

    @GetMapping(value = "/fhir/v1/mdp/stats", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Statistiques de supervision (Health Data Hub)",
            description = "Compteurs opérationnels uniquement, sans donnée personnelle. Réservé aux jetons "
                    + "portant le scope de service stats.read.")
    @ApiResponse(responseCode = "200", description = "Enveloppe de supervision",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = StatsResponse.class),
                    examples = @ExampleObject(name = "stats", value = SAMPLE)))
    @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Scope stats.read absent",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    public StatsResponse stats() {
        return stats.snapshot();
    }
}
