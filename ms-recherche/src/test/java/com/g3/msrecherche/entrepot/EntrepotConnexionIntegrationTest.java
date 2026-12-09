package com.g3.msrecherche.entrepot;

import com.g3.msrecherche.repository.EntrepotOmopRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.EmptySqlParameterSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.sql.Connection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Les deux sources de données sont bien séparées : JPA/Flyway sur recherche_db, et l'entrepôt OMOP
 * lu avec le rôle ms_recherche_ro, limité aux vues recherche_vues et en lecture seule.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"eureka.client.enabled=false", "spring.config.import="})
class EntrepotConnexionIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> RECHERCHE = new PostgreSQLContainer<>("postgres:16");

    @Container
    static final PostgreSQLContainer<?> ENTREPOT = EntrepotOmopTestContainer.creer();

    @DynamicPropertySource
    static void entrepot(DynamicPropertyRegistry registry) {
        EntrepotOmopTestContainer.enregistrer(registry, ENTREPOT);
    }

    @Autowired
    private DataSource dataSourcePrincipale;

    @Autowired
    private JdbcTemplate jdbcPrincipal;

    @Autowired
    @Qualifier("entrepot")
    private DataSource entrepotDataSource;

    @Autowired
    private EntrepotOmopRepository entrepot;

    @Test
    void laSourcePrincipaleResteRechercheDb() throws Exception {
        assertThat(dataSourcePrincipale).isNotSameAs(entrepotDataSource);
        try (Connection connexion = dataSourcePrincipale.getConnection()) {
            assertThat(connexion.getMetaData().getURL()).isEqualTo(RECHERCHE.getJdbcUrl());
        }
        // Flyway a bien migré recherche_db, et seulement elle
        assertThat(jdbcPrincipal.queryForObject("SELECT count(*) FROM recherche.projet", Integer.class)).isZero();
    }

    @Test
    void lEntrepotEstLuAvecLeRoleEnLectureSeule() throws Exception {
        try (Connection connexion = entrepotDataSource.getConnection()) {
            assertThat(connexion.getMetaData().getUserName()).isEqualTo("ms_recherche_ro");
            assertThat(connexion.isReadOnly()).isTrue();
        }
        assertThat(entrepot.compter("SELECT count(*) FROM recherche_vues.v_person",
                EmptySqlParameterSource.INSTANCE)).isZero();
    }

    @Test
    void lesTablesRegionalesSontInaccessibles() {
        assertThatThrownBy(() -> entrepot.lignes("SELECT * FROM region_fes.person", EmptySqlParameterSource.INSTANCE))
                .rootCause().hasMessageContaining("permission denied for schema region_fes");
    }

    @Test
    void lEcritureEstRefusee() {
        // Même une table temporaire est refusée : le rôle est en default_transaction_read_only
        assertThatThrownBy(() -> entrepot.lignes("CREATE TEMP TABLE essai (a int)", EmptySqlParameterSource.INSTANCE))
                .rootCause().hasMessageContaining("read-only transaction");
    }
}
