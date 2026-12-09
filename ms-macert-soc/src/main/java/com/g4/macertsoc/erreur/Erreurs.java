package com.g4.macertsoc.erreur;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.macertsoc.erreur.ErreurApi.DetailChamp;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

/** Construction et écriture du corps d'erreur commun ; utilisé par le web et par les filtres de sécurité. */
public final class Erreurs {

    /**
     * Clé MDC de l'identifiant de corrélation. Le filtre X-Correlation-ID (T4) doit utiliser cette même clé
     * pour que l'identifiant apparaisse dans les corps d'erreur et dans les journaux.
     */
    public static final String MDC_CORRELATION = "correlationId";

    private Erreurs() {
    }

    public static ErreurApi corps(CodeErreur code, String message, HttpServletRequest request, List<DetailChamp> details) {
        return corps(code.status(), code.name(), message, request, details);
    }

    public static ErreurApi corps(HttpStatus status, String code, String message, HttpServletRequest request,
                                  List<DetailChamp> details) {
        return new ErreurApi(
                status.value(),
                status.getReasonPhrase(),
                code,
                message,
                request == null ? null : chemin(request),
                Instant.now().truncatedTo(ChronoUnit.SECONDS),
                MDC.get(MDC_CORRELATION),
                details == null ? List.of() : List.copyOf(details));
    }

    /** Écrit l'erreur directement dans la réponse (filtres de sécurité, hors Spring MVC). */
    public static void ecrire(HttpServletResponse response, ObjectMapper mapper, ErreurApi erreur) throws IOException {
        response.setStatus(erreur.status());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        mapper.writeValue(response.getWriter(), erreur);
    }

    private static String chemin(HttpServletRequest request) {
        Object original = request.getAttribute("jakarta.servlet.error.request_uri");
        return original instanceof String uri ? uri : request.getRequestURI();
    }
}
