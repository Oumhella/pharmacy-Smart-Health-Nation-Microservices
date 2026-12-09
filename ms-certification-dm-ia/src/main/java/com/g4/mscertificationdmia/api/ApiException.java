package com.g4.mscertificationdmia.api;

import org.springframework.http.HttpStatus;

/** Base for business errors. Later: DossierStateException, BusinessException, etc. extend or wrap this. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() { return status; }
    public String getCode() { return code; }
}
