package com.g4.msaigrc.web;

import com.g4.msaigrc.config.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;

public final class ErrorResponseFactory {
    private ErrorResponseFactory() { }

    public static ErrorResponse create(HttpStatus status, String code, String message, HttpServletRequest request) {
        Object attribute = request.getAttribute(CorrelationIdFilter.ATTRIBUTE_NAME);
        String correlationId = attribute instanceof String value ? value : MDC.get("correlationId");
        return new ErrorResponse(status.value(), status.getReasonPhrase(), code, message,
                request.getRequestURI(), Instant.now(), correlationId == null ? "" : correlationId, List.of());
    }
}
