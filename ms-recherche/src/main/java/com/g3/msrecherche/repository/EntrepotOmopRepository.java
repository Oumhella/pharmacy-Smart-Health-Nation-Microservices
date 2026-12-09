package com.g3.msrecherche.repository;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

/**
 * Accès en lecture seule à l'entrepôt OMOP (vues du schéma recherche_vues, rôle ms_recherche_ro).
 * <p>
 * Remplace l'ancien client HTTP vers ms-entrepot-omop : ms-recherche lit directement la base.
 * Les requêtes sont construites ailleurs (liste fermée de vues et de colonnes, valeurs toujours passées
 * en paramètres nommés) : cette classe se contente de les exécuter.
 */
@Repository
public class EntrepotOmopRepository {

    private final NamedParameterJdbcTemplate entrepotJdbc;

    public EntrepotOmopRepository(@Qualifier("entrepot") NamedParameterJdbcTemplate entrepotJdbc) {
        this.entrepotJdbc = entrepotJdbc;
    }

    /** Requête renvoyant un seul nombre (ex. un {@code count(*)}). */
    public long compter(String sql, SqlParameterSource parametres) {
        Long resultat = entrepotJdbc.queryForObject(sql, parametres, Long.class);
        return resultat == null ? 0 : resultat;
    }

    /** Requête renvoyant des lignes ; chaque ligne est une map colonne → valeur (ordre des colonnes conservé). */
    public List<Map<String, Object>> lignes(String sql, SqlParameterSource parametres) {
        return entrepotJdbc.queryForList(sql, parametres);
    }
}
