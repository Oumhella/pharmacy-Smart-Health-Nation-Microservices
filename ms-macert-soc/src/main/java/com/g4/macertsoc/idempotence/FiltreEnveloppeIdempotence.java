package com.g4.macertsoc.idempotence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.erreur.Erreurs;
import com.g4.macertsoc.idempotence.ServiceIdempotence.ContexteIdempotence;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Enveloppe les requêtes {@code POST /api/v1/macert/**} pour permettre :
 * <ol>
 *     <li>la lecture réutilisable du corps JSON par {@link IntercepteurIdempotence} puis par Spring MVC ;</li>
 *     <li>la capture du statut et du corps de réponse 2xx afin de les mémoriser pour les rejeux (§8.5, T4).</li>
 * </ol>
 * Exécuté à {@code @Order(0)}, donc après la chaîne Spring Security (-100) : les 401/403 ne sont pas interceptés.
 */
@Component
@Order(0)
public class FiltreEnveloppeIdempotence extends OncePerRequestFilter {

    static final String ATTRIBUT_CONTEXTE = FiltreEnveloppeIdempotence.class.getName() + ".CONTEXTE";
    static final String ATTRIBUT_CORPS_OCTETS = FiltreEnveloppeIdempotence.class.getName() + ".CORPS";
    private static final String PREFIXE_API = "/api/v1/macert/";

    private final ServiceIdempotence serviceIdempotence;
    private final ObjectMapper mapper;

    public FiltreEnveloppeIdempotence(ServiceIdempotence serviceIdempotence, ObjectMapper mapper) {
        this.serviceIdempotence = serviceIdempotence;
        this.mapper = mapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest requete) {
        if (!HttpMethod.POST.matches(requete.getMethod())) {
            return true;
        }
        String uri = requete.getRequestURI();
        return uri == null || !uri.startsWith(PREFIXE_API);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse,
                                    FilterChain chaine) throws ServletException, IOException {
        HttpServletRequest requeteEnveloppee = requete;
        if (!estMultipart(requete)) {
            byte[] octets = StreamUtils.copyToByteArray(requete.getInputStream());
            requete.setAttribute(ATTRIBUT_CORPS_OCTETS, octets);
            requeteEnveloppee = new RequeteCorpsReutilisable(requete, octets);
        }

        ContentCachingResponseWrapper reponseEnveloppee = new ContentCachingResponseWrapper(reponse);
        try {
            chaine.doFilter(requeteEnveloppee, reponseEnveloppee);
            Object attr = requeteEnveloppee.getAttribute(ATTRIBUT_CONTEXTE);
            int statut = reponseEnveloppee.getStatus();
            if (attr instanceof ContexteIdempotence contexte && statut >= 200 && statut < 300) {
                String corps = new String(reponseEnveloppee.getContentAsByteArray(), StandardCharsets.UTF_8);
                try {
                    serviceIdempotence.enregistrerReponse(
                            contexte, statut, reponseEnveloppee.getContentType(), corps);
                } catch (ApiException conflit) {
                    reponseEnveloppee.resetBuffer();
                    Erreurs.ecrire(reponseEnveloppee, mapper,
                            Erreurs.corps(conflit.getCode(), conflit.getMessage(), requeteEnveloppee, List.of()));
                }
            }
        } finally {
            reponseEnveloppee.copyBodyToResponse();
        }
    }

    private static boolean estMultipart(HttpServletRequest requete) {
        String type = requete.getContentType();
        return type != null && type.toLowerCase().startsWith("multipart/");
    }

    /** Permet de lire le corps HTTP à la fois dans l'intercepteur et dans les contrôleurs Spring MVC. */
    private static final class RequeteCorpsReutilisable extends HttpServletRequestWrapper {

        private final byte[] corps;

        RequeteCorpsReutilisable(HttpServletRequest requete, byte[] corps) {
            super(requete);
            this.corps = corps;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream flux = new ByteArrayInputStream(corps);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return flux.read();
                }

                @Override
                public boolean isFinished() {
                    return flux.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            String encodage = getCharacterEncoding();
            Charset charset = encodage == null ? StandardCharsets.UTF_8 : Charset.forName(encodage);
            return new BufferedReader(new InputStreamReader(getInputStream(), charset));
        }
    }
}

