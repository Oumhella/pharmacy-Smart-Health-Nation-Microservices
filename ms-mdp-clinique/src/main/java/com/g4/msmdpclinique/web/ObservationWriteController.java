package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.fhir.mapper.ObservationMapper;
import com.g4.msmdpclinique.service.AuthenticatedUser;
import com.g4.msmdpclinique.service.ObservationWriteService;
import com.g4.msmdpclinique.web.dto.fhir.FhirObservation;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

/** Observation writes only; reads live in their own controller. */
@RestController
public class ObservationWriteController {

    private static final String EXAMPLE = """
            { "resourceType": "Observation", "status": "final",
              "category": [ { "coding": [ { "code": "vital-signs" } ] } ],
              "code": { "coding": [ { "code": "8867-4", "display": "Heart rate" } ] },
              "subject": { "reference": "Patient/pat-001" },
              "encounter": { "reference": "Encounter/cons-043" },
              "effectiveDateTime": "2026-12-05T10:05:00+01:00",
              "valueQuantity": { "value": 72, "unit": "/min" } }
            """;

    private final ObservationWriteService observations;
    private final ObservationMapper mapper;

    public ObservationWriteController(ObservationWriteService observations, ObservationMapper mapper) {
        this.observations = observations;
        this.mapper = mapper;
    }

    @PostMapping("/fhir/v1/mdp/Observation")
    @Operation(summary = "Ajouter une observation à une consultation",
            description = "Rôle MEDECIN, uniquement le médecin associé à la consultation. Accepté tant que la "
                    + "consultation n'est pas cancelled (sinon 409). Les observations ne sont ni modifiées ni "
                    + "supprimées : une correction est une nouvelle observation.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/fhir+json",
                    schema = @Schema(implementation = FhirObservation.class),
                    examples = @ExampleObject(name = "constante", value = EXAMPLE))))
    public ResponseEntity<FhirObservation> create(@RequestBody FhirObservation observation,
                                                  @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        ObservationWriteService.Recorded recorded = observations.create(observation,
                AuthenticatedUser.from(jwt, request.getRemoteAddr()));
        return ResponseEntity
                .created(URI.create("/fhir/v1/mdp/Observation/" + recorded.observation().id()))
                .body(mapper.toFhirSummary(recorded.observation(), recorded.consultationId(), recorded.patientId()));
    }
}
