package com.g4.macertsoc.integration;

/** Erreur levée lorsque le jeton {@code client_credentials} de S3 ne peut pas être obtenu auprès de G1 (§10.1). */
public class JetonSystemeIndisponibleException extends RuntimeException {

    public JetonSystemeIndisponibleException(String message) {
        super(message);
    }

    public JetonSystemeIndisponibleException(String message, Throwable cause) {
        super(message, cause);
    }
}

