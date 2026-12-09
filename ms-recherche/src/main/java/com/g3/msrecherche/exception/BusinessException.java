package com.g3.msrecherche.exception;

/** Règle métier violée, par ex. transition de statut interdite (409). */
public class BusinessException extends RuntimeException {

    public BusinessException(String message) {
        super(message);
    }
}
