package com.g4.macertsoc.idempotence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Purge périodique des clés d'idempotence expirées après 7 jours (§8.5, T4).
 */
@Component
public class PurgeIdempotenceJob {

    private static final Logger log = LoggerFactory.getLogger(PurgeIdempotenceJob.class);

    private final ServiceIdempotence serviceIdempotence;

    public PurgeIdempotenceJob(ServiceIdempotence serviceIdempotence) {
        this.serviceIdempotence = serviceIdempotence;
    }

    @Scheduled(
            initialDelayString = "${macert.idempotence.intervalle-purge:PT1H}",
            fixedDelayString = "${macert.idempotence.intervalle-purge:PT1H}")
    public void purger() {
        long supprimees = serviceIdempotence.purgerClesExpirees();
        if (supprimees > 0) {
            log.info("Purge idempotence : {} clé(s) expirée(s) supprimée(s).", supprimees);
        }
    }
}

