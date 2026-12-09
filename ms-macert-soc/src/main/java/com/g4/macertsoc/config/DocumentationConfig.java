package com.g4.macertsoc.config;

import com.g4.macertsoc.correlation.FiltreCorrelation;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * T33 · Documentation interactive {@code GET /docs} (§17.3) : toutes les routes de {@code /api/v1/macert/**},
 * le jeton Bearer de G1, l'en-tête {@code Idempotency-Key} obligatoire sur chaque POST (§8.5) et
 * l'en-tête de corrélation facultatif (§8.2).
 */
@Configuration
public class DocumentationConfig {

    static final String BEARER = "jeton-g1";

    @Bean
    OpenAPI documentationS3() {
        return new OpenAPI()
                .info(new Info()
                        .title("ms-macert-soc (S3) · maCERT-Santé & SOC")
                        .version("v2.3")
                        .description("Guichet national des incidents de cybersécurité en santé, SOC mutualisé, "
                                + "notification M2 vers S2 et enquêtes M4 auprès de S4. Contrat : "
                                + "doc/g4-ms-macert-soc-integration.md. Erreurs au format commun (§15)."))
                .addServersItem(new Server().url("/").description("Accès direct (port 8011) ou via l'api-gateway (8080)"))
                .components(new Components().addSecuritySchemes(BEARER, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
                        .description("Jeton d'accès émis par G1 (ms-identite-ins), audience platform-api.")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }

    /** Ajoute les en-têtes communs aux opérations ; {@code Idempotency-Key} est obligatoire sur les POST. */
    @Bean
    OpenApiCustomizer enTetesCommuns() {
        return api -> api.getPaths().forEach((chemin, item) -> {
            if (!chemin.startsWith("/api/v1/macert")) {
                return;
            }
            item.readOperationsMap().forEach((methode, operation) -> {
                operation.addParametersItem(new HeaderParameter()
                        .name(FiltreCorrelation.EN_TETE).required(false)
                        .description("Identifiant de corrélation (§8.2) ; généré par S3 s'il est absent.")
                        .schema(new StringSchema()));
                if (methode == PathItem.HttpMethod.POST) {
                    operation.addParametersItem(new HeaderParameter()
                            .name("Idempotency-Key").required(true)
                            .description("Obligatoire sur tous les POST (§8.5) : même clé + même contenu = même réponse, "
                                    + "conservée 7 jours.")
                            .schema(new StringSchema().maxLength(128)));
                }
            });
        });
    }
}
