package com.g4.macertsoc.erreur;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.web.error.ErrorAttributeOptions;
import org.springframework.boot.web.servlet.error.DefaultErrorAttributes;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Les erreurs qui n'atteignent pas Spring MVC (exception levée dans un filtre, par exemple) passent par
 * {@code /error} : leur corps reprend les mêmes clés que {@link ErreurApi}, sans message interne ni pile.
 */
@Component
public class AttributsErreur extends DefaultErrorAttributes {

    @Override
    public Map<String, Object> getErrorAttributes(WebRequest webRequest, ErrorAttributeOptions options) {
        HttpStatus status = status(webRequest);
        HttpServletRequest request = webRequest instanceof ServletWebRequest s ? s.getRequest() : null;
        CodeErreur code = GestionnaireErreurs.codePourStatut(status);
        String message = status.is5xxServerError() ? GestionnaireErreurs.MESSAGE_INTERNE : status.getReasonPhrase();
        ErreurApi e = Erreurs.corps(status, code.name(), message, request, null);

        Map<String, Object> corps = new LinkedHashMap<>();
        corps.put("status", e.status());
        corps.put("error", e.error());
        corps.put("code", e.code());
        corps.put("message", e.message());
        corps.put("path", e.path());
        corps.put("timestamp", e.timestamp());
        corps.put("correlation_id", e.correlationId());
        corps.put("details", e.details());
        return corps;
    }

    private static HttpStatus status(WebRequest request) {
        Object code = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE, RequestAttributes.SCOPE_REQUEST);
        if (code instanceof Integer valeur) {
            HttpStatus status = HttpStatus.resolve(valeur);
            if (status != null) {
                return status;
            }
        }
        return HttpStatus.INTERNAL_SERVER_ERROR;
    }
}
