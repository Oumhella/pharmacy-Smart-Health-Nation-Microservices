package com.g4.macertsoc.idempotence;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.erreur.ErreurApi.DetailChamp;
import com.g4.macertsoc.idempotence.ServiceIdempotence.ContexteIdempotence;
import com.g4.macertsoc.idempotence.ServiceIdempotence.RejeuIdempotent;
import com.g4.macertsoc.securite.AuthentificationMacert;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.WebUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Contrôle l'en-tête {@code Idempotency-Key} sur tous les {@code POST /api/v1/macert/**} (§8.2, §8.5, T4).
 * <p>
 * Exécuté dans Spring MVC après le {@code MultipartResolver} et la chaîne de sécurité :
 * <ul>
 *     <li>en-tête absent ou invalide → {@code 400 VALIDATION_ERROR} ;</li>
 *     <li>rejeu exact → écrit directement la réponse mémorisée sans rappeler le contrôleur ;</li>
 *     <li>même clé avec contenu différent → {@code 409 CONFLIT_IDEMPOTENCE}.</li>
 * </ul>
 */
@Component
public class IntercepteurIdempotence implements HandlerInterceptor {

    public static final String EN_TETE = "Idempotency-Key";
    private static final Pattern FORMAT_CLE = Pattern.compile("[\\x21-\\x7E]{1,128}");

    private final ServiceIdempotence serviceIdempotence;

    public IntercepteurIdempotence(ServiceIdempotence serviceIdempotence) {
        this.serviceIdempotence = serviceIdempotence;
    }

    @Override
    public boolean preHandle(HttpServletRequest requete, HttpServletResponse reponse, Object handler) throws IOException {
        if (!HttpMethod.POST.matches(requete.getMethod())) {
            return true;
        }
        String cle = requete.getHeader(EN_TETE);
        if (cle == null || !FORMAT_CLE.matcher(cle).matches()) {
            throw new ApiException(
                    CodeErreur.VALIDATION_ERROR,
                    "L'en-tête Idempotency-Key est obligatoire sur les requêtes POST.",
                    List.of(new DetailChamp(EN_TETE, "En-tête obligatoire (1 à 128 caractères sans espace).")));
        }

        String appelantSub = extraireSubAppelant();
        String empreinte = calculerEmpreinte(requete);

        Optional<RejeuIdempotent> rejeu = serviceIdempotence.chercherRejeu(appelantSub, cle, empreinte);
        if (rejeu.isPresent()) {
            RejeuIdempotent r = rejeu.get();
            reponse.setStatus(r.statut());
            reponse.setContentType(r.typeContenu());
            reponse.setCharacterEncoding(StandardCharsets.UTF_8.name());
            if (r.corps() != null && !r.corps().isEmpty()) {
                reponse.getWriter().write(r.corps());
            }
            return false;
        }

        requete.setAttribute(
                FiltreEnveloppeIdempotence.ATTRIBUT_CONTEXTE,
                new ContexteIdempotence(appelantSub, cle, requete.getMethod(), requete.getRequestURI(), empreinte));
        return true;
    }

    private static String extraireSubAppelant() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof AuthentificationMacert macert) {
            return macert.getUtilisateur().sub();
        }
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null || auth.getName().isBlank()) {
            throw new ApiException(CodeErreur.UNAUTHENTICATED, "Identité de l'appelant manquante.");
        }
        return auth.getName();
    }

    private static String calculerEmpreinte(HttpServletRequest requete) throws IOException {
        MessageDigest md = sha256();
        ajouter(md, requete.getMethod());
        ajouter(md, "\n");
        ajouter(md, requete.getRequestURI());
        if (requete.getQueryString() != null) {
            ajouter(md, "?");
            ajouter(md, requete.getQueryString());
        }
        ajouter(md, "\n");

        MultipartHttpServletRequest multipart = WebUtils.getNativeRequest(requete, MultipartHttpServletRequest.class);
        if (multipart != null) {
            empreinteMultipart(md, multipart);
        } else {
            Object attr = requete.getAttribute(FiltreEnveloppeIdempotence.ATTRIBUT_CORPS_OCTETS);
            if (attr instanceof byte[] octets) {
                md.update(octets);
            }
        }
        return HexFormat.of().formatHex(md.digest());
    }

    private static void empreinteMultipart(MessageDigest md, MultipartHttpServletRequest multipart) throws IOException {
        Map<String, String[]> params = new TreeMap<>(multipart.getParameterMap());
        for (var entry : params.entrySet()) {
            ajouter(md, "P:" + entry.getKey() + "=" + Arrays.toString(entry.getValue()) + "\n");
        }
        Map<String, List<MultipartFile>> fichiers = new TreeMap<>(multipart.getMultiFileMap());
        for (var entry : fichiers.entrySet()) {
            for (MultipartFile fichier : entry.getValue()) {
                ajouter(md, "F:" + entry.getKey() + ":" + fichier.getOriginalFilename() + ":" + fichier.getSize() + ":");
                try (InputStream in = fichier.getInputStream()) {
                    byte[] tampon = new byte[8192];
                    int lus;
                    while ((lus = in.read(tampon)) != -1) {
                        md.update(tampon, 0, lus);
                    }
                }
                ajouter(md, "\n");
            }
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Algorithme SHA-256 indisponible.", e);
        }
    }

    private static void ajouter(MessageDigest md, String texte) {
        md.update(texte.getBytes(StandardCharsets.UTF_8));
    }
}

