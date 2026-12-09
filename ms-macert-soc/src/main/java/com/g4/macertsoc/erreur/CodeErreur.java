package com.g4.macertsoc.erreur;

import org.springframework.http.HttpStatus;

/**
 * Codes d'erreur stables de S3 (§15). Les appelants se basent sur le code, jamais sur le message.
 * Chaque code porte son statut HTTP : {@code throw new ApiException(CodeErreur.INCIDENT_INCONNU, "...")}.
 */
public enum CodeErreur {

    VALIDATION_ERROR(HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    FORBIDDEN(HttpStatus.FORBIDDEN),
    INCIDENT_INCONNU(HttpStatus.NOT_FOUND),
    RECOMMANDATION_INCONNUE(HttpStatus.NOT_FOUND),
    CONFLIT_IDEMPOTENCE(HttpStatus.CONFLICT),
    CONFLIT_VERSION(HttpStatus.CONFLICT),
    TRANSITION_INTERDITE(HttpStatus.UNPROCESSABLE_ENTITY),
    REFERENCE_S2_INCONNUE(HttpStatus.UNPROCESSABLE_ENTITY),
    PERIODE_TROP_LONGUE(HttpStatus.UNPROCESSABLE_ENTITY),
    RECOMMANDATIONS_NON_CONFIRMEES(HttpStatus.UNPROCESSABLE_ENTITY),
    TROP_DE_REQUETES(HttpStatus.TOO_MANY_REQUESTS),
    S2_INDISPONIBLE(HttpStatus.BAD_GATEWAY),
    AUDIT_ERREUR(HttpStatus.BAD_GATEWAY),
    /** G1 n'a pas répondu lors de la vérification d'un compte (D23). */
    IDENTITE_INDISPONIBLE(HttpStatus.BAD_GATEWAY),
    SERVICE_INDISPONIBLE(HttpStatus.SERVICE_UNAVAILABLE),
    AUDIT_INDISPONIBLE(HttpStatus.GATEWAY_TIMEOUT),
    ERREUR_INTERNE(HttpStatus.INTERNAL_SERVER_ERROR),

    /* Codes techniques hors §15, pour les erreurs du framework (route inconnue, méthode, format). */
    RESSOURCE_INCONNUE(HttpStatus.NOT_FOUND),
    METHODE_NON_AUTORISEE(HttpStatus.METHOD_NOT_ALLOWED),
    FORMAT_NON_SUPPORTE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    CONTENU_TROP_VOLUMINEUX(HttpStatus.PAYLOAD_TOO_LARGE);

    private final HttpStatus status;

    CodeErreur(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
