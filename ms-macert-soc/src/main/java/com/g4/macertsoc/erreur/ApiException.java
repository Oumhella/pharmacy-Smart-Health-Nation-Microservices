package com.g4.macertsoc.erreur;

import com.g4.macertsoc.erreur.ErreurApi.DetailChamp;

import java.util.List;

/**
 * Erreur métier : le gestionnaire global la transforme en réponse au format commun (§8.4).
 * Le message est lisible par un humain (français) et ne contient jamais de donnée personnelle.
 */
public class ApiException extends RuntimeException {

    private final CodeErreur code;
    private final transient List<DetailChamp> details;

    public ApiException(CodeErreur code, String message) {
        this(code, message, List.of());
    }

    public ApiException(CodeErreur code, String message, List<DetailChamp> details) {
        super(message);
        this.code = code;
        this.details = List.copyOf(details);
    }

    public CodeErreur getCode() {
        return code;
    }

    public List<DetailChamp> getDetails() {
        return details;
    }

    /* Raccourcis pour les cas les plus fréquents. */

    public static ApiException validation(String champ, String message) {
        return new ApiException(CodeErreur.VALIDATION_ERROR, "La requête contient des champs invalides.",
                List.of(new DetailChamp(champ, message)));
    }

    public static ApiException incidentInconnu(String numero) {
        return new ApiException(CodeErreur.INCIDENT_INCONNU, "Incident inconnu : " + numero + ".");
    }

    public static ApiException recommandationInconnue(String id) {
        return new ApiException(CodeErreur.RECOMMANDATION_INCONNUE, "Recommandation inconnue : " + id + ".");
    }

    public static ApiException interdit(String message) {
        return new ApiException(CodeErreur.FORBIDDEN, message);
    }
}
