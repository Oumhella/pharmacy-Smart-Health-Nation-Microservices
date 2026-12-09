package com.g3.msrecherche.dto;

import java.time.Instant;

/** Corps JSON commun des erreurs de l'API. */
public record ErrorResponse(String code, String message, Instant timestamp) {

    public ErrorResponse(String code, String message) {
        this(code, message, Instant.now());
    }
}
