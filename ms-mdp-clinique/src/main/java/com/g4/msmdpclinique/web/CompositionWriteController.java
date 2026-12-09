package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.fhir.mapper.CompositionMapper;
import com.g4.msmdpclinique.service.AuthenticatedUser;
import com.g4.msmdpclinique.service.CompositionWriteService;
import com.g4.msmdpclinique.web.dto.fhir.FhirComposition;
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

/** Composition writes only; reads live in their own controller. */
@RestController
public class CompositionWriteController {

    private static final String EXAMPLE = """
            { "resourceType": "Composition", "status": "final",
              "type": { "coding": [ { "system": "http://loinc.org", "code": "11488-4" } ] },
              "subject": { "reference": "Patient/pat-001" },
              "encounter": { "reference": "Encounter/cons-043" },
              "author": [ { "reference": "Practitioner/INPE000000042", "display": "Nadia Benali" } ],
              "title": "Compte rendu de consultation",
              "section": [ { "title": "Conclusion", "text": { "status": "generated", "div": "Tension stabilisée." } } ] }
            """;

    private final CompositionWriteService service;
    private final CompositionMapper mapper;

    public CompositionWriteController(CompositionWriteService service, CompositionMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping("/fhir/v1/mdp/Composition")
    @Operation(summary = "Enregistrer le compte rendu d'une consultation",
            description = "Rôle MEDECIN, uniquement le médecin associé, qui est aussi author. Un seul compte rendu par consultation : le remplacer exige status=amended, et la version précédente est conservée.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/fhir+json",
                    schema = @Schema(implementation = FhirComposition.class),
                    examples = @ExampleObject(name = "exemple", value = EXAMPLE))))
    public ResponseEntity<FhirComposition> create(@RequestBody FhirComposition resource,
                                                  @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        Consultation written = service.create(resource, AuthenticatedUser.from(jwt, request.getRemoteAddr()));
        return ResponseEntity
                .created(URI.create("/fhir/v1/mdp/Composition/" + CompositionMapper.idOf(written.id())))
                .body(mapper.toFhir(written).orElseThrow());
    }
}
