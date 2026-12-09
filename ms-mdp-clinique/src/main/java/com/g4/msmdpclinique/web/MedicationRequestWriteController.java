package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.fhir.mapper.MedicationRequestMapper;
import com.g4.msmdpclinique.service.AuthenticatedUser;
import com.g4.msmdpclinique.service.MedicationRequestWriteService;
import com.g4.msmdpclinique.web.dto.fhir.FhirMedicationRequest;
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

/** MedicationRequest writes only; reads live in their own controller. */
@RestController
public class MedicationRequestWriteController {

    private static final String EXAMPLE = """
            { "resourceType": "MedicationRequest", "status": "active", "intent": "order",
              "medicationCodeableConcept": { "text": "Amlodipine 5 mg, comprimé",
                "coding": [ { "system": "http://www.whocc.no/atc", "code": "C08CA01" } ] },
              "subject": { "reference": "Patient/pat-001" },
              "encounter": { "reference": "Encounter/cons-043" },
              "dosageInstruction": [ { "text": "1 comprimé par jour le matin" } ],
              "dispenseRequest": { "validityPeriod": { "start": "2026-12-05", "end": "2027-03-05" },
                "numberOfRepeatsAllowed": 2, "quantity": { "value": 30, "unit": "comprimé" },
                "expectedSupplyDuration": { "value": 30, "unit": "jours" } } }
            """;

    private final MedicationRequestWriteService service;
    private final MedicationRequestMapper mapper;

    public MedicationRequestWriteController(MedicationRequestWriteService service, MedicationRequestMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping("/fhir/v1/mdp/MedicationRequest")
    @Operation(summary = "Enregistrer une prescription",
            description = "Rôle MEDECIN, uniquement le médecin associé à la consultation. Une prescription n'est jamais modifiée. dispenseRequest.expectedSupplyDuration est la durée du traitement en jours.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/fhir+json",
                    schema = @Schema(implementation = FhirMedicationRequest.class),
                    examples = @ExampleObject(name = "exemple", value = EXAMPLE))))
    public ResponseEntity<FhirMedicationRequest> create(@RequestBody FhirMedicationRequest resource,
                                                        @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        MedicationRequestWriteService.Recorded recorded = service.create(resource,
                AuthenticatedUser.from(jwt, request.getRemoteAddr()));
        return ResponseEntity
                .created(URI.create("/fhir/v1/mdp/MedicationRequest/" + recorded.prescription().id()))
                .body(mapper.toFhir(recorded.prescription(), recorded.consultation()));
    }
}
