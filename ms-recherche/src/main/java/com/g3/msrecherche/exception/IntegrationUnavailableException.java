package com.g3.msrecherche.exception;

/** Dépendance ou contrat distant nécessaire à une fonctionnalité indisponible. */
public class IntegrationUnavailableException extends RuntimeException {

    public IntegrationUnavailableException(String message) {
        super(message);
    }
}
