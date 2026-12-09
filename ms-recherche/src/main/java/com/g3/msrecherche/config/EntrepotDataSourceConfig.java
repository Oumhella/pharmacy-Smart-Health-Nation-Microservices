package com.g3.msrecherche.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import javax.sql.DataSource;

/**
 * Deuxième source de données : l'entrepôt OMOP (data-hub-postgres), en lecture seule.
 * <p>
 * {@code defaultCandidate = false} : ce bean n'est injecté que si on le demande avec {@code @Qualifier("entrepot")}.
 * La source principale (recherche_db) reste celle de Spring Boot, utilisée par JPA, Flyway et le JdbcTemplate par
 * défaut. Aucune migration ni entité n'est jamais appliquée à l'entrepôt.
 * <p>
 * Connexion avec le rôle ms_recherche_ro, qui ne voit que les vues du schéma recherche_vues (contrat avec l'équipe
 * Entrepôt : ms-entrepot-omop/db/init/10_recherche_vues.sh). Le pool est ouvert à la première requête : l'application
 * démarre même si l'entrepôt est indisponible.
 */
@Configuration(proxyBeanMethods = false)
public class EntrepotDataSourceConfig {

    /** Délai maximal d'une requête sur l'entrepôt, en secondes (le rôle a aussi statement_timeout = 30 s). */
    static final int TIMEOUT_REQUETE_SECONDES = 30;

    @Bean(defaultCandidate = false)
    @Qualifier("entrepot")
    @ConfigurationProperties("recherche.entrepot.datasource")
    HikariDataSource entrepotDataSource() {
        HikariDataSource dataSource = DataSourceBuilder.create().type(HikariDataSource.class).build();
        // Connexions marquées en lecture seule. La vraie garantie reste côté base : le rôle ms_recherche_ro
        // est en default_transaction_read_only et n'a que SELECT sur les vues.
        dataSource.setReadOnly(true);
        dataSource.setPoolName("entrepot-omop");
        return dataSource;
    }

    @Bean(defaultCandidate = false)
    @Qualifier("entrepot")
    NamedParameterJdbcTemplate entrepotJdbc(@Qualifier("entrepot") DataSource entrepotDataSource) {
        JdbcTemplate jdbc = new JdbcTemplate(entrepotDataSource);
        jdbc.setQueryTimeout(TIMEOUT_REQUETE_SECONDES);
        jdbc.setFetchSize(500);
        return new NamedParameterJdbcTemplate(jdbc);
    }
}
