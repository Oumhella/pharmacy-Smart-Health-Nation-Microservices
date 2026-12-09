package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.web.dto.ErrorResponse;
import com.g4.msmdpclinique.web.dto.ErrorResponse.FieldErrorDetail;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.util.List;

/** Turns every exception reaching the web layer into the uniform {@link ErrorResponse}. */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    static final String INTERNAL_MESSAGE = "Une erreur interne est survenue. Réessayez plus tard ou contactez le "
            + "support en indiquant le correlation_id.";

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApiException(ApiException ex, HttpServletRequest request) {
        return ResponseEntity.status(ex.getStatus())
                .body(ApiErrors.of(ex.getStatus(), ex.getCode(), ex.getMessage(), request));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiErrors.of(HttpStatus.FORBIDDEN, ErrorCodes.FORBIDDEN, "Accès refusé.", request));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(ApiErrors.of(
                HttpStatus.INTERNAL_SERVER_ERROR, ErrorCodes.INTERNAL_ERROR, INTERNAL_MESSAGE, request));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        List<FieldErrorDetail> details = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldErrorDetail(error.getField(), error.getDefaultMessage()))
                .toList();
        return body(HttpStatus.BAD_REQUEST, "La requête contient des champs invalides.", request, details, headers);
    }

    /** Every other Spring MVC exception: 400, 404, 405, 413, 415, 503... */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        if (status == null) {
            status = HttpStatus.INTERNAL_SERVER_ERROR;
        }
        String message = switch (status) {
            case BAD_REQUEST -> "Requête invalide.";
            case NOT_FOUND -> "Ressource introuvable.";
            case METHOD_NOT_ALLOWED -> "Méthode HTTP non autorisée pour cette ressource.";
            case NOT_ACCEPTABLE -> "Format de réponse demandé non disponible.";
            case PAYLOAD_TOO_LARGE -> "Requête trop volumineuse.";
            case UNSUPPORTED_MEDIA_TYPE -> "Type de contenu non pris en charge.";
            case SERVICE_UNAVAILABLE -> "Service temporairement indisponible. Réessayez plus tard.";
            default -> status.is5xxServerError() ? INTERNAL_MESSAGE : "Requête invalide.";
        };
        return body(status, message, request, List.of(), headers);
    }

    private static ResponseEntity<Object> body(HttpStatus status, String message, WebRequest request,
                                               List<FieldErrorDetail> details, HttpHeaders headers) {
        HttpServletRequest servlet = request instanceof ServletWebRequest web ? web.getRequest() : null;
        ErrorResponse error = ApiErrors.of(status, ErrorCodes.forStatus(status.value()), message, servlet, details);
        return ResponseEntity.status(status).headers(headers).body(error);
    }
}
