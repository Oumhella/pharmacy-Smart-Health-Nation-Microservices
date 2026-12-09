package ma.smarthealth.g5.discharge.exception;

import jakarta.validation.ConstraintViolationException;
import ma.smarthealth.g5.discharge.client.g4.G4ResourceNotFoundException;
import ma.smarthealth.g5.discharge.client.g4.G4InvalidResponseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.time.Instant;
import org.springframework.http.ResponseEntity;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, Object>> handleApiException(ApiException exception) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", exception.getStatus().value());
        body.put("code", exception.getCode());
        body.put("message", exception.getStatus().is5xxServerError() ? "Erreur du service." : exception.getMessage());
        return ResponseEntity.status(exception.getStatus()).body(body);
    }

    @ExceptionHandler(DischargeNotFoundException.class)
    public ProblemDetail notFound() { return problem(HttpStatus.NOT_FOUND, "DISCHARGE_NOT_FOUND", "Discharge workflow not found."); }
    @ExceptionHandler(DischargeStepNotFoundException.class)
    public ProblemDetail stepNotFound() { return problem(HttpStatus.NOT_FOUND, "DISCHARGE_STEP_NOT_FOUND", "Discharge step not found."); }
    @ExceptionHandler(DischargeAlreadyExistsException.class)
    public ProblemDetail alreadyExists() { return problem(HttpStatus.CONFLICT, "DISCHARGE_ALREADY_EXISTS", "A discharge workflow already exists for this encounter."); }
    @ExceptionHandler(InvalidDischargeTransitionException.class)
    public ProblemDetail invalidTransition() { return problem(HttpStatus.CONFLICT, "INVALID_DISCHARGE_TRANSITION", "The discharge status transition is not allowed."); }
    @ExceptionHandler(DischargeValidationException.class)
    public ProblemDetail validationFailed() { return problem(HttpStatus.UNPROCESSABLE_ENTITY, "DISCHARGE_VALIDATION_FAILED", "The discharge conditions are not met."); }
    @ExceptionHandler(DpiServiceUnavailableException.class)
    public ProblemDetail dpiUnavailable() { return problem(HttpStatus.SERVICE_UNAVAILABLE, "DPI_SERVICE_UNAVAILABLE", "The DPI service is temporarily unavailable."); }

    @ExceptionHandler(G4ResourceNotFoundException.class)
    public ProblemDetail g4NotFound(G4ResourceNotFoundException exception) {
        if (exception.getResource() == G4ResourceNotFoundException.Resource.ENCOUNTER)
            return problem(HttpStatus.NOT_FOUND, "G4_ENCOUNTER_NOT_FOUND", "Encounter not found.");
        return problem(HttpStatus.BAD_GATEWAY, "G4_INVALID_RESPONSE", "The DPI service returned an unexpected result.");
    }
    @ExceptionHandler(G4InvalidResponseException.class)
    public ProblemDetail g4Invalid() { return problem(HttpStatus.BAD_GATEWAY, "G4_INVALID_RESPONSE", "The DPI service returned an unexpected result."); }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail bodyValidation(MethodArgumentNotValidException exception) {
        List<FieldError> errors = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldError(safeField(error.getField()), "Invalid value."))
                .distinct().toList();
        return validation(errors);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail constraintValidation(ConstraintViolationException exception) {
        List<FieldError> errors = exception.getConstraintViolations().stream()
                .map(violation -> new FieldError(safeField(violation.getPropertyPath().toString()), "Invalid value."))
                .distinct().toList();
        return validation(errors);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HandlerMethodValidationException.class,
            MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public ProblemDetail invalidRequest(Exception exception) { return validation(List.of()); }

    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail responseStatus(ResponseStatusException exception) {
        if (exception.getStatusCode().value() == 400) return validation(List.of());
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "An internal error occurred.");
    }

    // Let Spring Security's filter chain handle authentication and authorization failures.
    @ExceptionHandler({AccessDeniedException.class, AuthenticationException.class})
    public void security(RuntimeException exception) { throw exception; }

    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected(Exception exception) {
        LOG.error("Unexpected discharge request failure; code=INTERNAL_SERVER_ERROR");
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR", "An internal error occurred.");
    }

    private static ProblemDetail validation(List<FieldError> errors) {
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Request validation failed.");
        problem.setProperty("errors", errors);
        return problem;
    }

    private static String safeField(String field) {
        return field.matches("[A-Za-z0-9_.\\[\\]]{1,150}") ? field : "request";
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }

    public record FieldError(String field, String message) {}
}
