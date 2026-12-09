package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.fhir.mapper.DocumentReferenceMapper;
import com.g4.msmdpclinique.service.AuthenticatedUser;
import com.g4.msmdpclinique.service.DocumentReferenceWriteService;
import com.g4.msmdpclinique.web.dto.fhir.FhirDocumentReference;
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

/** DocumentReference writes only; reads live in their own controller. */
@RestController
public class DocumentReferenceWriteController {

    private static final String EXAMPLE = """
            { "resourceType": "DocumentReference", "status": "current",
              "type": { "coding": [ { "code": "lab_report" } ] },
              "subject": { "reference": "Patient/pat-001" },
              "description": "Bilan sanguin",
              "content": [ { "attachment": { "contentType": "application/pdf",
                "url": "/fhir/v1/mdp/files/patient-pat-001/consult-cons-043/bilan-sanguin.pdf" } } ],
              "context": { "encounter": [ { "reference": "Encounter/cons-043" } ] } }
            """;

    private final DocumentReferenceWriteService service;
    private final DocumentReferenceMapper mapper;

    public DocumentReferenceWriteController(DocumentReferenceWriteService service, DocumentReferenceMapper mapper) {
        this.service = service;
        this.mapper = mapper;
    }

    @PostMapping("/fhir/v1/mdp/DocumentReference")
    @Operation(summary = "Référencer un fichier envoyé comme document de la consultation",
            description = "Rôle MEDECIN, uniquement le médecin associé à la consultation, qui ne doit pas être "
                    + "cancelled. Le fichier doit d'abord être envoyé par POST /files : sa clé doit être sous "
                    + "patient-{id}/consult-{id}/ du patient et de la consultation indiqués, et ne pas déjà être "
                    + "référencée. Les documents ne sont ni modifiés ni supprimés.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
                    mediaType = "application/fhir+json",
                    schema = @Schema(implementation = FhirDocumentReference.class),
                    examples = @ExampleObject(name = "bilan", value = EXAMPLE))))
    public ResponseEntity<FhirDocumentReference> create(@RequestBody FhirDocumentReference document,
                                                        @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        DocumentReferenceWriteService.Recorded recorded = service.create(document,
                AuthenticatedUser.from(jwt, request.getRemoteAddr()));
        return ResponseEntity
                .created(URI.create("/fhir/v1/mdp/DocumentReference/" + recorded.document().id()))
                .body(mapper.toFhir(recorded.document(), recorded.patientId(), recorded.consultationId()));
    }
}
