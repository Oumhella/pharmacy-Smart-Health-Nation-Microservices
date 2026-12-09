package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.service.AuthenticatedUser;
import com.g4.msmdpclinique.fhir.mapper.EncounterMapper;
import com.g4.msmdpclinique.service.EncounterCreationService;
import com.g4.msmdpclinique.service.EncounterUpdateService;
import com.g4.msmdpclinique.web.dto.fhir.FhirEncounter;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/** Encounter writes only; reads live in their own controller. */
@RestController
public class EncounterWriteController {

    private static final String ASSIGN_EXAMPLE = """
            { "resourceType": "Encounter",
              "participant": [ { "individual": {
                  "reference": "Practitioner/INPE000000042",
                  "nom": "Benali", "prenom": "Nadia", "specialite": "Cardiologue" } } ] }
            """;
    private static final String FINISH_EXAMPLE = """
            { "resourceType": "Encounter", "status": "finished",
              "period": { "end": "2026-12-05T11:00:00+01:00" } }
            """;

    private final EncounterCreationService encounters;
    private final EncounterUpdateService updates;
    private final EncounterMapper mapper;

    public EncounterWriteController(EncounterCreationService encounters, EncounterUpdateService updates,
                                    EncounterMapper mapper) {
        this.encounters = encounters;
        this.updates = updates;
        this.mapper = mapper;
    }

    @PostMapping("/fhir/v1/mdp/Encounter")
    public ResponseEntity<FhirEncounter> create(@RequestBody FhirEncounter encounter,
                                                @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        Consultation created = encounters.create(encounter, AuthenticatedUser.from(jwt, request.getRemoteAddr()));
        return ResponseEntity.created(URI.create("/fhir/v1/mdp/Encounter/" + created.id()))
                .body(encounter.asCreated(created.id()));
    }

    @PatchMapping("/fhir/v1/mdp/Encounter/{id}")
    @Operation(summary = "Associer le médecin, ou mettre à jour status / period.end",
            description = "Une seule intention par requête. participant : rôle RECEPTIONNISTE. status et "
                    + "period.end : rôle MEDECIN, uniquement sur une consultation dont il est le médecin. "
                    + "Une consultation cancelled n'est plus modifiable ; une consultation finished n'accepte "
                    + "que la correction de period.end par son médecin (sinon 409).",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/fhir+json",
                    schema = @Schema(implementation = FhirEncounter.class),
                    examples = {
                            @ExampleObject(name = "association", value = ASSIGN_EXAMPLE),
                            @ExampleObject(name = "cloture", value = FINISH_EXAMPLE)})))
    public FhirEncounter update(@PathVariable String id, @RequestBody FhirEncounter patch,
                                @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return mapper.toFhir(updates.update(id, patch, AuthenticatedUser.from(jwt, request.getRemoteAddr())));
    }
}
