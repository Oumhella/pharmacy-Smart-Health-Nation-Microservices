package com.g3.msrecherche.entrepot;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Entrepôt OMOP de test : PostgreSQL initialisé avec les vrais scripts de ms-entrepot-omop
 * (schéma OMOP des 3 régions + vues recherche_vues et rôle ms_recherche_ro).
 * ms-recherche s'y connecte avec le rôle en lecture seule, comme en production.
 */
public final class EntrepotOmopTestContainer {

    public static final String MOT_DE_PASSE_RO = "ro-test";

    private EntrepotOmopTestContainer() {
    }

    @SuppressWarnings("resource")
    public static PostgreSQLContainer<?> creer() {
        return new PostgreSQLContainer<>("postgres:16")
                .withDatabaseName("hdh")
                .withEnv("RECHERCHE_RO_PASSWORD", MOT_DE_PASSE_RO)
                .withCopyFileToContainer(
                        MountableFile.forHostPath("../ms-entrepot-omop/db/omop_schema.sql"),
                        "/docker-entrypoint-initdb.d/00_omop_schema.sql")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("../ms-entrepot-omop/db/init/10_recherche_vues.sh"),
                        "/docker-entrypoint-initdb.d/10_recherche_vues.sh");
    }

    /** Connexion de ms-recherche à l'entrepôt de test, avec le rôle en lecture seule. */
    public static void enregistrer(DynamicPropertyRegistry registry, PostgreSQLContainer<?> entrepot) {
        registry.add("recherche.entrepot.datasource.jdbc-url", entrepot::getJdbcUrl);
        registry.add("recherche.entrepot.datasource.username", () -> "ms_recherche_ro");
        registry.add("recherche.entrepot.datasource.password", () -> MOT_DE_PASSE_RO);
    }
}
