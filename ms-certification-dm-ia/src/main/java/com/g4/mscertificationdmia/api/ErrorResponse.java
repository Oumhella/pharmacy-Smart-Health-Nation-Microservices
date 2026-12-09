package com.g4.mscertificationdmia.api;

import java.time.Instant;

/** Error envelope of spec section 7.1, same shape in every service. */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String code,
        String message,
        String path,
        String correlationId) {
}
