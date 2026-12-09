package com.g4.macertsoc.persistance;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;

/**
 * Verrou optimiste (§15 : {@code 409 CONFLIT_VERSION}). Toute entité modifiable par plusieurs personnes
 * (incident, recommandation) hérite de cette classe : si deux analystes modifient le même incident,
 * le second reçoit 409 et doit relire avant de refaire son action.
 * <p>
 * Colonne attendue dans la table (migration Flyway, T2) : {@code version BIGINT NOT NULL DEFAULT 0}.
 * L'exception est traduite par {@code GestionnaireErreurs#conflitVersion}.
 */
@MappedSuperclass
public abstract class EntiteVersionnee {

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    public long getVersion() {
        return version;
    }
}
