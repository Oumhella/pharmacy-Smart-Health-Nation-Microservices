package com.g4.macertsoc.config;

import com.g4.macertsoc.conservation.ServiceConservation;
import com.g4.macertsoc.incidents.ServiceIncidents;
import com.g4.macertsoc.m2.ServiceM2;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tâches de fond de S3 (désactivables par {@code macert.metier.taches-planifiees=false}, comme en test) :
 * <ul>
 *     <li>T17 (F5) : drapeau « en retard » sur les incidents non qualifiés dans le délai, chaque minute ;</li>
 *     <li>T18 (§10.2) : envoi des notifications M2 en attente vers S2, toutes les 10 s.</li>
 *     <li>T34 (§16) : purge des enquêtes M4 (1 an après la clôture) et des incidents terminés (5 ans), chaque nuit.</li>
 * </ul>
 * Les services sont appelés à travers leur proxy Spring : chaque passage a sa propre transaction.
 */
@Component
@ConditionalOnProperty(name = "macert.metier.taches-planifiees", havingValue = "true", matchIfMissing = true)
public class TachesPlanifiees {

    private static final Logger log = LoggerFactory.getLogger(TachesPlanifiees.class);

    private final ServiceIncidents incidents;
    private final ServiceM2 m2;
    private final ServiceConservation conservation;

    public TachesPlanifiees(ServiceIncidents incidents, ServiceM2 m2, ServiceConservation conservation) {
        this.incidents = incidents;
        this.m2 = m2;
        this.conservation = conservation;
    }

    @Scheduled(fixedDelayString = "${macert.metier.retards-intervalle:PT1M}", initialDelayString = "PT20S")
    public void marquerRetards() {
        try {
            incidents.marquerRetards();
        } catch (RuntimeException e) {
            log.error("Tâche des retards de qualification en erreur : {}", e.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "${macert.metier.m2-intervalle:PT10S}", initialDelayString = "PT15S")
    public void envoyerNotificationsM2() {
        try {
            m2.envoyerEnAttente();
        } catch (RuntimeException e) {
            log.error("Tâche d'envoi M2 en erreur : {}", e.getClass().getSimpleName());
        }
    }

    /** Chaque nuit à 3 h (UTC) ; les incidents sont supprimés par lots, chacun dans sa transaction. */
    @Scheduled(cron = "${macert.metier.conservation-cron:0 0 3 * * *}", zone = "UTC")
    public void appliquerConservation() {
        try {
            conservation.purgerAudits();
            long lot;
            do {
                lot = conservation.purgerIncidents();
            } while (lot == ServiceConservation.LOT);
        } catch (RuntimeException e) {
            log.error("Tâche de conservation en erreur : {}", e.getClass().getSimpleName());
        }
    }
}
