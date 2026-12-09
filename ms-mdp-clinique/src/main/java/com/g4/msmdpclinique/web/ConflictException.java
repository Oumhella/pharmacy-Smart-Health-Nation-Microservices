package com.g4.msmdpclinique.web;

import org.springframework.http.HttpStatus;

public class ConflictException extends ApiException {

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, ErrorCodes.DATA_CONFLICT, message);
    }
}
