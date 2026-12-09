package com.g3.msrecherche.requete;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;

/**
 * Requête prête à exécuter sur l'entrepôt : SQL avec paramètres nommés ({@code :regions}, {@code :debut}…)
 * et leurs valeurs. Aucune valeur saisie par un utilisateur n'apparaît dans le texte SQL.
 */
public record RequeteOmop(String sql, MapSqlParameterSource parametres) {
}
