package com.g3.msrecherche.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/** Propriétés "recherche.*" de application.yml. */
@ConfigurationProperties(prefix = "recherche")
public record RechercheProperties(Entrepot entrepot, Confidentialite confidentialite, Cors cors) {

    public RechercheProperties(Entrepot entrepot, Cors cors) {
        this(entrepot, new Confidentialite(10), cors);
    }

    /**
     * Entrepôt OMOP lu en direct (la connexion elle-même est dans recherche.entrepot.datasource).
     *
     * @param limiteLignes nombre maximal de lignes renvoyées par une extraction
     */
    public record Entrepot(int limiteLignes) {
    }

    public record Confidentialite(int seuilEffectif) {
    }

    public record Cors(List<String> allowedOrigins) {
    }
}
