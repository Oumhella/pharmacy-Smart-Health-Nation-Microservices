package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.fhir.mapper.AllergyIntoleranceMapper;
import com.g4.msmdpclinique.service.AllergyWriteService;
import com.g4.msmdpclinique.service.AuthenticatedUser;
import com.g4.msmdpclinique.web.dto.fhir.FhirAllergyIntolerance;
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

/** AllergyIntolerance writes only; reads live in their own controller. */
@RestController
public class AllergyIntoleranceWriteController {

    private static final String EXAMPLE = """
            { "resourceType": "AllergyIntolerance",
              "clinicalStatus": { "coding": [ { "code": "active" } ] },
              "type": "allergy", "criticality": "high",
              "code": { "text": "Aspirine" },
              "patient": { "reference": "Patient/pat-001" },
              "recordedDate": "2026-12-05",
              "reaction": [ { "manifestation": [ { "text": "Urticaire" } ], "severity": "moderate" } ] }
            """;

    private final AllergyWriteService service;
    private final AllergyIntoleranceMapper mapper;

    public AllergyIntoleranceWriteController(AllergyWriteService service, AllergyIntoleranceMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping("/fhir/v1/mdp/AllergyIntolerance")
    @Operation(summary = "Enregistrer une allergie ou une intolérance",
            description = "Rôle MEDECIN ayant au moins une consultation non annulée avec le patient. patient.reference accepte l'identifiant S4 ou l'INS.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/fhir+json",
                    schema = @Schema(implementation = FhirAllergyIntolerance.class),
                    examples = @ExampleObject(name = "exemple", value = EXAMPLE))))
    public ResponseEntity<FhirAllergyIntolerance> create(@RequestBody FhirAllergyIntolerance resource,
                                                         @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        AllergyWriteService.Recorded recorded = service.create(resource,
                AuthenticatedUser.from(jwt, request.getRemoteAddr()));
        return ResponseEntity
                .created(URI.create("/fhir/v1/mdp/AllergyIntolerance/" + recorded.allergy().id()))
                .body(mapper.toFhir(recorded.allergy(), recorded.patientId()));
    }
}
