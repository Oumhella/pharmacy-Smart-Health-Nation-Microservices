package com.g4.macertsoc.erreur;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import com.g4.macertsoc.erreur.ErreurApi.DetailChamp;
import jakarta.persistence.OptimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Transforme toute exception de la couche web en corps d'erreur commun (§8.4, §15).
 * <ul>
 *     <li>{@link ApiException} : son code et son statut (erreurs métier) ;</li>
 *     <li>validation, JSON illisible, champ inconnu, valeur hors liste : 400 {@code VALIDATION_ERROR} ;</li>
 *     <li>verrou optimiste : 409 {@code CONFLIT_VERSION} (l'incident a été modifié entre-temps) ;</li>
 *     <li>tout le reste : 500 {@code ERREUR_INTERNE}, journalisé avec le correlation_id, sans détail interne.</li>
 * </ul>
 * Les journaux ne contiennent jamais le corps de la requête, ni de jeton, ni de valeur saisie (§16).
 */
@RestControllerAdvice
public class GestionnaireErreurs extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GestionnaireErreurs.class);

    static final String MESSAGE_VALIDATION = "La requête contient des champs invalides.";
    static final String MESSAGE_INTERNE =
            "Une erreur interne est survenue. Réessayez plus tard ou transmettez le correlation_id à l'équipe G4.";

    /* ------------------------------------------------------------------ erreurs métier */

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErreurApi> metier(ApiException ex, HttpServletRequest request) {
        if (ex.getCode().status().is5xxServerError()) {
            log.error("Erreur {} sur {}", ex.getCode(), request.getRequestURI(), ex);
        } else {
            log.debug("Erreur métier {} sur {}", ex.getCode(), request.getRequestURI());
        }
        return reponse(ex.getCode(), ex.getMessage(), request, ex.getDetails());
    }

    /** §15 : 409 CONFLIT_VERSION, à relire puis à refaire (verrou optimiste JPA, voir EntiteVersionnee). */
    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<ErreurApi> conflitVersion(Exception ex, HttpServletRequest request) {
        return reponse(CodeErreur.CONFLIT_VERSION,
                "La ressource a été modifiée entre-temps. Relisez-la puis refaites votre action.", request, List.of());
    }

    /* ------------------------------------------------------------------ sécurité dans les contrôleurs */

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErreurApi> interdit(AccessDeniedException ex, HttpServletRequest request) {
        return reponse(CodeErreur.FORBIDDEN, "Accès refusé.", request, List.of());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ErreurApi> nonAuthentifie(AuthenticationException ex, HttpServletRequest request) {
        return reponse(CodeErreur.UNAUTHENTICATED, "Authentification requise (jeton Bearer valide).", request, List.of());
    }

    /* ------------------------------------------------------------------ validation */

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErreurApi> contrainte(ConstraintViolationException ex, HttpServletRequest request) {
        List<DetailChamp> details = ex.getConstraintViolations().stream()
                .map(v -> new DetailChamp(versJson(dernierNoeud(v.getPropertyPath().toString())), v.getMessage()))
                .toList();
        return reponse(CodeErreur.VALIDATION_ERROR, MESSAGE_VALIDATION, request, details);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        List<DetailChamp> details = new ArrayList<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(e -> details.add(new DetailChamp(versJson(e.getField()), e.getDefaultMessage())));
        ex.getBindingResult().getGlobalErrors()
                .forEach(e -> details.add(new DetailChamp(e.getObjectName(), e.getDefaultMessage())));
        return objet(CodeErreur.VALIDATION_ERROR, MESSAGE_VALIDATION, request, details);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
                                                                            HttpHeaders headers, HttpStatusCode status,
                                                                            WebRequest request) {
        List<DetailChamp> details = ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream().map(e -> new DetailChamp(
                        versJson(r.getMethodParameter().getParameterName()), e.getDefaultMessage())))
                .toList();
        return objet(CodeErreur.VALIDATION_ERROR, MESSAGE_VALIDATION, request, details);
    }

    /** JSON illisible, champ inconnu (§8.3), valeur hors liste, type incorrect. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        Throwable cause = ex.getCause();
        DetailChamp detail;
        if (cause instanceof UnrecognizedPropertyException inconnu) {
            detail = new DetailChamp(inconnu.getPropertyName(), "Champ inconnu.");
        } else if (cause instanceof InvalidFormatException format && format.getTargetType() != null
                && format.getTargetType().isEnum()) {
            detail = new DetailChamp(chemin(format), "Valeur non autorisée ; valeurs possibles : "
                    + valeursEnum(format.getTargetType()) + ".");
        } else if (cause instanceof MismatchedInputException mauvaisType && !mauvaisType.getPath().isEmpty()) {
            detail = new DetailChamp(chemin(mauvaisType), "Type ou format invalide.");
        } else {
            detail = new DetailChamp("body", "Corps JSON absent ou illisible.");
        }
        return objet(CodeErreur.VALIDATION_ERROR, MESSAGE_VALIDATION, request, List.of(detail));
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(MissingServletRequestParameterException ex,
                                                                          HttpHeaders headers, HttpStatusCode status,
                                                                          WebRequest request) {
        return objet(CodeErreur.VALIDATION_ERROR, MESSAGE_VALIDATION, request,
                List.of(new DetailChamp(ex.getParameterName(), "Paramètre obligatoire.")));
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers,
                                                        HttpStatusCode status, WebRequest request) {
        String nom = ex.getPropertyName() == null ? "parametre" : ex.getPropertyName();
        Class<?> type = ex.getRequiredType();
        String message = type != null && type.isEnum()
                ? "Valeur non autorisée ; valeurs possibles : " + valeursEnum(type) + "."
                : "Type ou format invalide.";
        return objet(CodeErreur.VALIDATION_ERROR, MESSAGE_VALIDATION, request, List.of(new DetailChamp(nom, message)));
    }

    /* ------------------------------------------------------------------ erreurs techniques du framework */

    @Override
    protected ResponseEntity<Object> handleNoResourceFoundException(NoResourceFoundException ex, HttpHeaders headers,
                                                                    HttpStatusCode status, WebRequest request) {
        return objet(CodeErreur.RESSOURCE_INCONNUE, "Ressource inconnue.", request, List.of());
    }

    @Override
    protected ResponseEntity<Object> handleHttpRequestMethodNotSupported(HttpRequestMethodNotSupportedException ex,
                                                                         HttpHeaders headers, HttpStatusCode status,
                                                                         WebRequest request) {
        return objet(CodeErreur.METHODE_NON_AUTORISEE, "Méthode " + ex.getMethod() + " non autorisée sur cette route.",
                request, List.of());
    }

    @Override
    protected ResponseEntity<Object> handleHttpMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex,
                                                                     HttpHeaders headers, HttpStatusCode status,
                                                                     WebRequest request) {
        return objet(CodeErreur.FORMAT_NON_SUPPORTE, "Content-Type non supporté (application/json attendu).",
                request, List.of());
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException ex,
                                                                          HttpHeaders headers, HttpStatusCode status,
                                                                          WebRequest request) {
        return objet(CodeErreur.CONTENU_TROP_VOLUMINEUX, "Fichier trop volumineux.", request, List.of());
    }

    /** Toute autre exception MVC : on garde son statut, avec un code technique cohérent. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        if (status == null || status.is5xxServerError()) {
            log.error("Erreur technique sur {}", servlet(request) == null ? "?" : servlet(request).getRequestURI(), ex);
            return objet(CodeErreur.ERREUR_INTERNE, MESSAGE_INTERNE, request, List.of());
        }
        ErreurApi erreur = Erreurs.corps(status, codePourStatut(status).name(), status.getReasonPhrase(),
                servlet(request), List.of());
        return ResponseEntity.status(status).headers(headers).body(erreur);
    }

    /* ------------------------------------------------------------------ inattendu */

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErreurApi> inattendu(Exception ex, HttpServletRequest request) {
        log.error("Erreur inattendue sur {} {}", request.getMethod(), request.getRequestURI(), ex);
        return reponse(CodeErreur.ERREUR_INTERNE, MESSAGE_INTERNE, request, List.of());
    }

    /* ------------------------------------------------------------------ outils */

    static CodeErreur codePourStatut(HttpStatus status) {
        return switch (status) {
            case UNAUTHORIZED -> CodeErreur.UNAUTHENTICATED;
            case FORBIDDEN -> CodeErreur.FORBIDDEN;
            case NOT_FOUND -> CodeErreur.RESSOURCE_INCONNUE;
            case METHOD_NOT_ALLOWED -> CodeErreur.METHODE_NON_AUTORISEE;
            case UNSUPPORTED_MEDIA_TYPE -> CodeErreur.FORMAT_NON_SUPPORTE;
            case PAYLOAD_TOO_LARGE -> CodeErreur.CONTENU_TROP_VOLUMINEUX;
            case TOO_MANY_REQUESTS -> CodeErreur.TROP_DE_REQUETES;
            case SERVICE_UNAVAILABLE -> CodeErreur.SERVICE_INDISPONIBLE;
            default -> status.is5xxServerError() ? CodeErreur.ERREUR_INTERNE : CodeErreur.VALIDATION_ERROR;
        };
    }

    private static ResponseEntity<ErreurApi> reponse(CodeErreur code, String message, HttpServletRequest request,
                                                     List<DetailChamp> details) {
        return ResponseEntity.status(code.status()).body(Erreurs.corps(code, message, request, details));
    }

    private static ResponseEntity<Object> objet(CodeErreur code, String message, WebRequest request,
                                                List<DetailChamp> details) {
        return ResponseEntity.status(code.status()).body(Erreurs.corps(code, message, servlet(request), details));
    }

    private static HttpServletRequest servlet(WebRequest request) {
        return request instanceof ServletWebRequest s ? s.getRequest() : null;
    }

    private static String chemin(JsonMappingException ex) {
        return ex.getPath().stream()
                .map(r -> r.getFieldName() != null ? r.getFieldName() : "[" + r.getIndex() + "]")
                .collect(Collectors.joining(".")).replace(".[", "[");
    }

    private static String valeursEnum(Class<?> type) {
        Object[] valeurs = type.getEnumConstants();
        List<String> noms = new ArrayList<>();
        for (Object v : valeurs) {
            noms.add(((Enum<?>) v).name());
        }
        return String.join(", ", noms);
    }

    private static String dernierNoeud(String chemin) {
        int i = chemin.lastIndexOf('.');
        return i < 0 ? chemin : chemin.substring(i + 1);
    }

    /** Nom Java (camelCase) vers nom JSON (snake_case, §8.3) : {@code dateDetection} → {@code date_detection}. */
    static String versJson(String champ) {
        return champ == null ? null : champ.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase();
    }
}
