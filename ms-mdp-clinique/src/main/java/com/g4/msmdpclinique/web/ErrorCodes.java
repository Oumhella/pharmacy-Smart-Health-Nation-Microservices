package com.g4.msmdpclinique.web;

/**
 * Stable {@code code} values (conventions.md §5). Two additions, both taken from G1:
 * {@code DATA_CONFLICT} for 409s and {@code INTERNAL_ERROR} for unexpected 500s.
 */
public enum ErrorCodes {
    UNAUTHENTICATED,
    FORBIDDEN,
    RESOURCE_NOT_FOUND,
    DATA_CONFLICT,
    MALFORMED_REQUEST,
    UNSUPPORTED_MEDIA_TYPE,
    PAYLOAD_TOO_LARGE,
    TOO_MANY_REQUESTS,
    SERVICE_UNAVAILABLE,
    INTERNAL_ERROR;

    public static ErrorCodes forStatus(int status) {
        return switch (status) {
            case 401 -> UNAUTHENTICATED;
            case 403 -> FORBIDDEN;
            case 404 -> RESOURCE_NOT_FOUND;
            case 409 -> DATA_CONFLICT;
            case 413 -> PAYLOAD_TOO_LARGE;
            case 415 -> UNSUPPORTED_MEDIA_TYPE;
            case 429 -> TOO_MANY_REQUESTS;
            case 503 -> SERVICE_UNAVAILABLE;
            default -> status >= 500 ? INTERNAL_ERROR : MALFORMED_REQUEST;
        };
    }
}
