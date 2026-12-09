package com.g4.msmdpclinique.web;

import org.springframework.http.HttpStatus;

public class BadRequestException extends ApiException {

    public BadRequestException(String message) {
        super(HttpStatus.BAD_REQUEST, ErrorCodes.MALFORMED_REQUEST, message);
    }
}
