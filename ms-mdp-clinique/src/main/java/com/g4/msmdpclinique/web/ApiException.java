package com.g4.msmdpclinique.web;

import org.springframework.http.HttpStatus;

/** An error with a known status and stable code, rendered by {@link GlobalExceptionHandler}. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final ErrorCodes code;

    public ApiException(HttpStatus status, ErrorCodes code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public ErrorCodes getCode() {
        return code;
    }
}
