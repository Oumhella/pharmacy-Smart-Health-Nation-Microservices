package com.g4.macertsoc.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

/**
 * Configuration de S3 (§17.2). Chaque valeur vient d'une variable d'environnement ;
 * le démarrage échoue si une valeur obligatoire manque.
 *
 * @param delaiQualification         délai de qualification d'un incident (4 h)
 * @param delaiQualificationCritique délai de qualification d'un incident CRITIQUE (30 min)
 * @param regroupementFenetre        fenêtre de regroupement des alertes de la porte commune (2 h, §11.5)
 * @param sourcesAutorisees          services autorisés à appeler POST /evenements (valeur initiale, §11.4)
 * @param m4                         limites de l'enquête M4 (§9.4)
 * @param stubsEnabled               bouchons S1, S2 et S4 (dev et tests)
 * @param client                     identifiants client_credentials de S3 auprès de G1
 * @param services                   adresses des services appelés
 */
@Validated
@ConfigurationProperties(prefix = "macert")
public record MacertProperties(
        @NotNull Duration delaiQualification,
        @NotNull Duration delaiQualificationCritique,
        @NotNull Duration regroupementFenetre,
        @NotEmpty List<String> sourcesAutorisees,
        @Valid @NotNull M4 m4,
        boolean stubsEnabled,
        @Valid @NotNull Client client,
        @Valid @NotNull Services services) {

    /** §9.4 : période maximale d'une enquête et délai de réponse de S4 par page. */
    public record M4(@NotNull Duration periodeMax, @NotNull Duration timeout) {
    }

    /** Le secret n'est jamais dans Git : il arrive par MACERT_CLIENT_SECRET (§16). */
    public record Client(@NotBlank String id, String secret) {

        @Override
        public String toString() {
            return "Client[id=" + id + ", secret=***]";
        }
    }

    public record Services(
            @NotBlank String identityBaseUrl,
            @NotBlank String s1BaseUrl,
            @NotBlank String s2BaseUrl,
            @NotBlank String s4BaseUrl) {
    }
}
