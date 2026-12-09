package com.g4.macertsoc.conservation;

import com.g4.macertsoc.config.OptionsMetier;
import com.g4.macertsoc.incident.StatutIncident;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Stream;

/**
 * T34 · Durées de conservation du §16 :
 * <ul>
 *     <li>résultats d'enquête M4 : supprimés 1 an après la clôture de l'incident ;</li>
 *     <li>incidents terminés (CLOS ou FAUSSE_ALERTE) et tout ce qui s'y rattache (historique, messages,
 *     pièces jointes et leurs fichiers, alertes, recommandations, outbox M2, décisions S2) : supprimés
 *     5 ans après leur création. Un incident encore ouvert n'est jamais supprimé.</li>
 * </ul>
 * Les clés d'idempotence (7 jours) ont leur propre purge ({@code PurgeIdempotenceJob}).
 * Les journaux ne contiennent que des comptages : aucun numéro, aucun identifiant de compte.
 */
@Service
public class ServiceConservation {

    private static final Logger log = LoggerFactory.getLogger(ServiceConservation.class);

    /** Nombre d'incidents supprimés par passage, pour garder des transactions courtes. */
    public static final int LOT = 200;

    /** Tables rattachées à un incident, dans l'ordre de suppression (avant l'incident lui-même). */
    private static final List<String> TABLES_RATTACHEES = List.of(
            "historique", "message", "piece_jointe", "evenement", "recommandation", "audit_m4", "outbox_m2", "decision_s2");

    public record Bilan(long auditsSupprimes, long incidentsSupprimes) {
    }

    private final EntityManager em;
    private final Clock horloge;
    private final Path racinePiecesJointes;

    public ServiceConservation(EntityManager em, Clock horloge, OptionsMetier options) {
        this.em = em;
        this.horloge = horloge;
        this.racinePiecesJointes = Path.of(options.dossierPiecesJointes()).toAbsolutePath().normalize();
    }

    /** Limite des enquêtes : clôture antérieure à maintenant moins 1 an. */
    Instant limiteAudits() {
        return horloge.instant().atOffset(ZoneOffset.UTC).minusYears(1).toInstant();
    }

    /** Limite des incidents : création antérieure à maintenant moins 5 ans. */
    Instant limiteIncidents() {
        return horloge.instant().atOffset(ZoneOffset.UTC).minusYears(5).toInstant();
    }

    @Transactional
    public long purgerAudits() {
        int n = em.createQuery("delete from AuditM4 a where a.incident.id in "
                        + "(select i.id from Incident i where i.dateCloture is not null and i.dateCloture < :limite)")
                .setParameter("limite", limiteAudits())
                .executeUpdate();
        if (n > 0) {
            log.info("Conservation §16 : {} résultat(s) d'enquête M4 supprimé(s) (clôture > 1 an).", n);
        }
        return n;
    }

    /** Supprime au plus {@link #LOT} incidents terminés de plus de 5 ans ; renvoie le nombre supprimé. */
    @Transactional
    public long purgerIncidents() {
        List<Long> ids = em.createQuery("select i.id from Incident i where i.creeLe < :limite "
                        + "and i.statut in :termines order by i.creeLe", Long.class)
                .setParameter("limite", limiteIncidents())
                .setParameter("termines", List.of(StatutIncident.CLOS, StatutIncident.FAUSSE_ALERTE))
                .setMaxResults(LOT)
                .getResultList();
        if (ids.isEmpty()) {
            return 0;
        }
        List<String> numeros = em.createQuery("select i.numero from Incident i where i.id in :ids", String.class)
                .setParameter("ids", ids)
                .getResultList();
        em.flush();
        for (String table : TABLES_RATTACHEES) {
            // SQL natif : l'historique est @Immutable côté Hibernate, mais sa suppression au terme légal est voulue.
            em.createNativeQuery("delete from " + table + " where incident_id in (:ids)")
                    .setParameter("ids", ids)
                    .executeUpdate();
        }
        int n = em.createNativeQuery("delete from incident where id in (:ids)")
                .setParameter("ids", ids)
                .executeUpdate();
        em.clear();
        supprimerFichiersApresValidation(numeros);
        log.info("Conservation §16 : {} incident(s) terminé(s) de plus de 5 ans supprimé(s).", n);
        return n;
    }

    /** Les fichiers ne sont effacés qu'une fois la suppression en base validée. */
    private void supprimerFichiersApresValidation(List<String> numeros) {
        Runnable effacer = () -> numeros.forEach(this::supprimerDossier);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            effacer.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                effacer.run();
            }
        });
    }

    private void supprimerDossier(String numero) {
        Path dossier = racinePiecesJointes.resolve(numero).normalize();
        if (!dossier.startsWith(racinePiecesJointes) || dossier.equals(racinePiecesJointes) || !Files.isDirectory(dossier)) {
            return;
        }
        try (Stream<Path> contenu = Files.walk(dossier)) {
            contenu.sorted((a, b) -> b.getNameCount() - a.getNameCount()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    log.warn("Conservation §16 : un fichier n'a pas pu être supprimé ({}).", e.getClass().getSimpleName());
                }
            });
        } catch (IOException e) {
            log.warn("Conservation §16 : dossier de pièces jointes illisible ({}).", e.getClass().getSimpleName());
        }
    }
}
