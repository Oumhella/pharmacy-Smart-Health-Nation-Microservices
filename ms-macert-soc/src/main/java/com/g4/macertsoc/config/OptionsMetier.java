package com.g4.macertsoc.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Réglages des fonctions métier (phase 1), sous {@code macert.metier}.
 *
 * @param dossierPiecesJointes répertoire de stockage des pièces jointes, hors base (§9.8)
 * @param tachesPlanifiees     active les tâches planifiées (retards F5, envoi M2) ; désactivé en test
 * @param cacheStats           durée de vie du cache de {@code GET /stats} (§9.9)
 * @param cacheComptes         durée de vie du cache de la liste des analystes lue chez G1 (D23)
 */
@ConfigurationProperties(prefix = "macert.metier")
public record OptionsMetier(
        @DefaultValue("./data/pieces-jointes") String dossierPiecesJointes,
        @DefaultValue("true") boolean tachesPlanifiees,
        @DefaultValue("PT5M") Duration cacheStats,
        @DefaultValue("PT5M") Duration cacheComptes) {
}
