package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.service.AuthenticatedUser;
import com.g4.msmdpclinique.service.ResearchConsentService;
import com.g4.msmdpclinique.web.dto.ErrorResponse;
import com.g4.msmdpclinique.web.dto.ResearchConsentRequest;
import com.g4.msmdpclinique.web.dto.ResearchConsentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** The patient portal's consent toggle. Non-FHIR, under our gateway route (conventions.md §5). */
@RestController
@Tag(name = "Consentement recherche")
public class ResearchConsentController {

    private static final String REQUEST_EXAMPLE = """
            {"granted": true}""";
    private static final String RESPONSE_EXAMPLE = """
            {"ins": "INS-0000000001", "granted": true, "updated_at": "2026-12-08T10:15:30.123Z",
             "updated_by": "patient"}""";

    private final ResearchConsentService service;

    public ResearchConsentController(ResearchConsentService service) {
        this.service = service;
    }

    // No check and no audit here: ReadPermissionFilter does both for every GET.
    @GetMapping(value = "/fhir/v1/mdp/patient/{ins}/research-consent", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Lire le consentement à la recherche",
            description = "Rôle PATIENT, sur son propre dossier uniquement (claim ins égale à {ins}). Un dossier "
                    + "sans valeur enregistrée répond granted=false, updated_at et updated_by à null.")
    @ApiResponse(responseCode = "200", description = "Valeur enregistrée",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ResearchConsentResponse.class),
                    examples = @ExampleObject(name = "consentement", value = RESPONSE_EXAMPLE)))
    @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Pas le rôle PATIENT, ou pas son propre dossier",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    public ResearchConsentResponse read(@PathVariable String ins) {
        return response(ins, service.current(ins));
    }

    @PutMapping(value = "/fhir/v1/mdp/patient/{ins}/research-consent",
            consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Donner ou retirer le consentement à la recherche",
            description = "Rôle PATIENT, sur son propre dossier uniquement (claim ins égale à {ins}).",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true, content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ResearchConsentRequest.class),
                    examples = @ExampleObject(name = "consentement", value = REQUEST_EXAMPLE))))
    @ApiResponse(responseCode = "200", description = "Valeur enregistrée",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ResearchConsentResponse.class),
                    examples = @ExampleObject(name = "consentement", value = RESPONSE_EXAMPLE)))
    @ApiResponse(responseCode = "400", description = "granted absent ou non booléen",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Jeton absent ou invalide",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Pas le rôle PATIENT, ou pas son propre dossier",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Aucun dossier pour cet INS",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponse.class)))
    public ResearchConsentResponse update(@PathVariable String ins, @RequestBody ResearchConsentRequest body,
                                          @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        // A real JSON boolean only: "true" or 1 must not be read as a consent.
        if (!(body.granted() instanceof Boolean granted)) {
            throw new BadRequestException("granted est obligatoire et doit valoir true ou false.");
        }
        Patient.ResearchConsent consent = service.update(ins, granted,
                AuthenticatedUser.from(jwt, request.getRemoteAddr()));
        return response(ins, consent);
    }

    private static ResearchConsentResponse response(String ins, Patient.ResearchConsent consent) {
        return new ResearchConsentResponse(ins, consent.granted(), consent.updatedAt(), consent.updatedBy());
    }
}
