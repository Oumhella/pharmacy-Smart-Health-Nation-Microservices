package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.security.CorrelationIdFilter;
import com.g4.msmdpclinique.web.dto.ErrorResponse;
import com.g4.msmdpclinique.web.dto.ErrorResponse.FieldErrorDetail;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;

/** Single place building {@link ErrorResponse}s: advice, security handlers and {@code /error}. */
public final class ApiErrors {

    private ApiErrors() {
    }

    public static ErrorResponse of(HttpStatus status, ErrorCodes code, String message, HttpServletRequest request) {
        return of(status, code, message, request, List.of());
    }

    public static ErrorResponse of(HttpStatus status, ErrorCodes code, String message, HttpServletRequest request,
                                   List<FieldErrorDetail> details) {
        return new ErrorResponse(status.value(), status.getReasonPhrase(), code.name(), message,
                path(request), Instant.now(), correlationId(request), List.copyOf(details));
    }

    private static String path(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Object original = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        return original != null ? original.toString() : request.getRequestURI();
    }

    private static String correlationId(HttpServletRequest request) {
        if (request != null && request.getAttribute(CorrelationIdFilter.ATTRIBUTE_NAME) instanceof String id) {
            return id;
        }
        return MDC.get(CorrelationIdFilter.MDC_KEY);
    }
}
