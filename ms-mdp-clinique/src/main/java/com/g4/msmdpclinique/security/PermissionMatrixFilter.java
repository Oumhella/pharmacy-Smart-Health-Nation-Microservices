package com.g4.msmdpclinique.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.fhir.mapper.EncounterMapper;
import com.g4.msmdpclinique.service.AuditEventService;
import com.g4.msmdpclinique.service.AuthenticatedUser;
import com.g4.msmdpclinique.web.ApiErrors;
import com.g4.msmdpclinique.web.ErrorCodes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Applies {@link PermissionMatrix} after authentication; a refusal is audited with outcome 4. This is the
 * coarse role check only: which consultation a caller may write to, and which change each role may make, is
 * decided by the write services. <strong>A write route that is not listed here is open to any
 * authenticated caller.</strong> Not a bean, so that Spring Boot does not also register it outside the
 * security chain.
 */
public class PermissionMatrixFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(PermissionMatrixFilter.class);
    private static final Pattern PATIENT_REFERENCE = Pattern.compile("Patient/([A-Za-z0-9.-]{1,64})");
    private static final int MAX_INSPECTED_BYTES = 64 * 1024;

    /** A route passes when the caller's roles grant any of its operations. */
    private record GuardedWrite(RequestMatcher matcher, Set<PermissionMatrix.Operation> operations, String action,
                                String resource, String scope, String refusal) {
    }

    private final List<GuardedWrite> guardedWrites = List.of(
            new GuardedWrite(route(HttpMethod.POST, "/fhir/v1/mdp/Encounter"),
                    EnumSet.of(PermissionMatrix.Operation.ENCOUNTER_CREATE), AuditEventService.ACTION_CREATE,
                    "Consultation", "encounter.write", "Votre rôle ne permet pas de créer une consultation."),
            new GuardedWrite(route(HttpMethod.PATCH, "/fhir/v1/mdp/Encounter/{id}"),
                    EnumSet.of(PermissionMatrix.Operation.ENCOUNTER_ASSIGN_DOCTOR,
                            PermissionMatrix.Operation.ENCOUNTER_UPDATE), AuditEventService.ACTION_UPDATE,
                    "Consultation", "encounter.write", "Votre rôle ne permet pas de modifier une consultation."),
            new GuardedWrite(route(HttpMethod.POST, "/fhir/v1/mdp/Observation"),
                    EnumSet.of(PermissionMatrix.Operation.OBSERVATION_CREATE), AuditEventService.ACTION_CREATE,
                    "Observation", "observation.write", "Votre rôle ne permet pas d'ajouter une observation."),
            new GuardedWrite(route(HttpMethod.POST, "/fhir/v1/mdp/Composition"),
                    EnumSet.of(PermissionMatrix.Operation.COMPOSITION_CREATE), AuditEventService.ACTION_CREATE,
                    "Composition", "composition.write", "Votre rôle ne permet pas d'enregistrer un compte rendu."),
            new GuardedWrite(route(HttpMethod.POST, "/fhir/v1/mdp/MedicationRequest"),
                    EnumSet.of(PermissionMatrix.Operation.MEDICATION_REQUEST_CREATE), AuditEventService.ACTION_CREATE,
                    "MedicationRequest", "medicationrequest.write", "Votre rôle ne permet pas de prescrire."),
            new GuardedWrite(route(HttpMethod.POST, "/fhir/v1/mdp/AllergyIntolerance"),
                    EnumSet.of(PermissionMatrix.Operation.ALLERGY_CREATE), AuditEventService.ACTION_CREATE,
                    "AllergyIntolerance", "allergy.write", "Votre rôle ne permet pas d'enregistrer une allergie."),
            new GuardedWrite(route(HttpMethod.POST, "/fhir/v1/mdp/files"),
                    EnumSet.of(PermissionMatrix.Operation.FILES_WRITE), AuditEventService.ACTION_CREATE,
                    "DocumentReference", "files.write", "Votre rôle ne permet pas d'envoyer un fichier."),
            new GuardedWrite(route(HttpMethod.POST, "/fhir/v1/mdp/DocumentReference"),
                    EnumSet.of(PermissionMatrix.Operation.DOCUMENT_REFERENCE_CREATE), AuditEventService.ACTION_CREATE,
                    "DocumentReference", "documentreference.write",
                    "Votre rôle ne permet pas de référencer un document."),
            new GuardedWrite(route(HttpMethod.PUT, "/fhir/v1/mdp/patient/{ins}/research-consent"),
                    EnumSet.of(PermissionMatrix.Operation.RESEARCH_CONSENT_UPDATE), AuditEventService.ACTION_UPDATE,
                    "Patient", "consent.write", "Seul le patient peut modifier son consentement."));

    private final AuditEventService audit;
    private final ObjectMapper objectMapper;

    public PermissionMatrixFilter(AuditEventService audit, ObjectMapper objectMapper) {
        this.audit = audit;
        this.objectMapper = objectMapper;
    }

    /** Same path parsing as Spring MVC, so an encoded path cannot reach the controller unchecked. */
    private static RequestMatcher route(HttpMethod method, String pattern) {
        return PathPatternRequestMatcher.withDefaults().matcher(method, pattern);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        GuardedWrite write = guardedWrites.stream()
                .filter(candidate -> candidate.matcher().matches(request))
                .findFirst().orElse(null);
        if (write == null) {
            filterChain.doFilter(request, response);
            return;
        }
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token)) {
            deny(request, response, write.refusal());
            return;
        }
        AuthenticatedUser caller = AuthenticatedUser.from(token.getToken(), request.getRemoteAddr());
        if (write.operations().stream()
                .anyMatch(operation -> PermissionMatrix.grantingRole(operation, caller.matrixRoles()).isPresent())) {
            filterChain.doFilter(request, response);
            return;
        }
        try {
            // A create has no id yet but names the patient in its body; an update names the id, or the patient's
            // INS, in its path.
            boolean create = AuditEventService.ACTION_CREATE.equals(write.action());
            Map<String, String> path = write.matcher().matcher(request).getVariables();
            AuditEvent.EntityRef entity = create
                    ? new AuditEvent.EntityRef(write.resource(), null, patientIdOf(request))
                    : new AuditEvent.EntityRef(write.resource(), EncounterMapper.idOrNull(path.get("id")),
                            EncounterMapper.idOrNull(path.get("ins")));
            audit.record(write.action(), AuditEventService.OUTCOME_REFUSED, caller, caller.firstRole(), entity,
                    write.scope(), "permission_denied");
        } catch (RuntimeException e) {
            log.error("Could not audit a refused {} write by {}", write.resource(), caller.auditIdentity(), e);
        }
        deny(request, response, write.refusal());
    }

    private void deny(HttpServletRequest request, HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getWriter(), ApiErrors.of(HttpStatus.FORBIDDEN, ErrorCodes.FORBIDDEN,
                message, request));
    }

    /** Best effort, for the audit trail only. The refused body is never processed further. */
    private String patientIdOf(HttpServletRequest request) {
        try {
            byte[] body = request.getInputStream().readNBytes(MAX_INSPECTED_BYTES);
            JsonNode resource = objectMapper.readTree(body);
            // AllergyIntolerance names its patient under "patient", the other resources under "subject".
            String reference = resource.path("subject").path("reference")
                    .asText(resource.path("patient").path("reference").asText(""));
            Matcher matcher = PATIENT_REFERENCE.matcher(reference);
            return matcher.matches() ? matcher.group(1) : null;
        } catch (IOException e) {
            return null;
        }
    }
}
