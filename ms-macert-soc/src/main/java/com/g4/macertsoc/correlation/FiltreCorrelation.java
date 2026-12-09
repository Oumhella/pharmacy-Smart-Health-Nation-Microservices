package com.g4.macertsoc.correlation;

import com.g4.macertsoc.erreur.Erreurs;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Gère l'en-tête {@code X-Correlation-ID} (§8.2, T4) :
 * <ul>
 *     <li>reprend l'identifiant fourni s'il respecte un format sûr (évite l'injection de journaux) ;</li>
 *     <li>génère un UUID sinon ;</li>
 *     <li>place l'identifiant dans le MDC ({@link Erreurs#MDC_CORRELATION}) pour les journaux et les erreurs ;</li>
 *     <li>le renvoie dans l'en-tête {@code X-Correlation-ID} de la réponse.</li>
 * </ul>
 * Exécuté avant la chaîne de sécurité pour que les erreurs 401/403 portent aussi le {@code correlation_id}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FiltreCorrelation extends OncePerRequestFilter {

    public static final String EN_TETE = "X-Correlation-ID";
    private static final Pattern FORMAT_SUR = Pattern.compile("[A-Za-z0-9._:/-]{1,64}");

    /** Identifiant de corrélation du fil d'exécution courant, s'il est présent dans le MDC. */
    public static Optional<String> idCourant() {
        String id = MDC.get(Erreurs.MDC_CORRELATION);
        return (id == null || id.isBlank()) ? Optional.empty() : Optional.of(id);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse,
                                    FilterChain chaine) throws ServletException, IOException {
        String recu = requete.getHeader(EN_TETE);
        String correlationId = (recu != null && FORMAT_SUR.matcher(recu).matches())
                ? recu
                : UUID.randomUUID().toString();

        MDC.put(Erreurs.MDC_CORRELATION, correlationId);
        reponse.setHeader(EN_TETE, correlationId);
        try {
            chaine.doFilter(requete, reponse);
        } finally {
            MDC.remove(Erreurs.MDC_CORRELATION);
        }
    }
}

