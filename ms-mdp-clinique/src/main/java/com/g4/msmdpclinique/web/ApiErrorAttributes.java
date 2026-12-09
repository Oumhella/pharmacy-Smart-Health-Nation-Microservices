package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.web.dto.ErrorResponse;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.web.error.ErrorAttributeOptions;
import org.springframework.boot.web.servlet.error.DefaultErrorAttributes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;

import java.util.LinkedHashMap;
import java.util.Map;

/** Gives Spring Boot's {@code /error} body the same keys as {@link ErrorResponse}. */
@Component
public class ApiErrorAttributes extends DefaultErrorAttributes {

    @Override
    public Map<String, Object> getErrorAttributes(WebRequest webRequest, ErrorAttributeOptions options) {
        Object code = webRequest.getAttribute(RequestDispatcher.ERROR_STATUS_CODE, RequestAttributes.SCOPE_REQUEST);
        HttpStatus status = code instanceof Integer value && HttpStatus.resolve(value) != null
                ? HttpStatus.resolve(value)
                : HttpStatus.INTERNAL_SERVER_ERROR;
        HttpServletRequest request = webRequest instanceof ServletWebRequest servlet ? servlet.getRequest() : null;
        String message = status.is5xxServerError() ? GlobalExceptionHandler.INTERNAL_MESSAGE : status.getReasonPhrase();
        ErrorResponse error = ApiErrors.of(status, ErrorCodes.forStatus(status.value()), message, request);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", error.status());
        body.put("error", error.error());
        body.put("code", error.code());
        body.put("message", error.message());
        body.put("path", error.path());
        body.put("timestamp", error.timestamp());
        body.put("correlation_id", error.correlationId());
        body.put("details", error.details());
        return body;
    }
}
