package com.g4.mscertificationdmia.api;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import com.g4.mscertificationdmia.api.dto.IncidentNotification;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.service.SuspensionService;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Comparator;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * M2 (S3 -> S2): a serious incident involves a certified AI (spec 4.4, S3 contract v2.3 §10.2).
 * Only S3's client_credentials token is accepted (SecurityConfig). Idempotency-Key is mandatory.
 * Always answers 202 {"reference_s2": ...}, including for a replay of the same notification.
 */
@RestController
@RequestMapping("/api/v1/certification")
public class IncidentController {

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9._:\\-]{1,100}");

    private final SuspensionService service;
    private final ObjectReader strictReader;
    private final Validator validator;

    public IncidentController(SuspensionService service, ObjectMapper mapper, Validator validator) {
        this.service = service;
        this.validator = validator;
        // contract §8.3: unknown fields are refused (400)
        this.strictReader = mapper.readerFor(IncidentNotification.class)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    @PostMapping(path = "/incidents", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('SERVICE')")
    public ResponseEntity<Map<String, String>> receive(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                                       @RequestBody JsonNode body) {
        if (!KEY.matcher(idempotencyKey).matches()) {
            throw badRequest("Idempotency-Key must be 1-100 characters among [A-Za-z0-9._:-].");
        }
        IncidentNotification notification;
        try {
            notification = strictReader.readValue(body);
        } catch (IOException e) {
            throw badRequest("Invalid M2 body: unknown field, wrong type or malformed date.");
        }
        Set<ConstraintViolation<IncidentNotification>> violations = validator.validate(notification);
        if (!violations.isEmpty()) {
            throw badRequest(violations.stream()
                    .sorted(Comparator.comparing(v -> v.getPropertyPath().toString()))
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .collect(Collectors.joining("; ")));
        }
        var receipt = service.receive(notification.toIncident(), idempotencyKey, CurrentUser.current().uid());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("reference_s2", receipt.referenceS2()));
    }

    private static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message);
    }
}
