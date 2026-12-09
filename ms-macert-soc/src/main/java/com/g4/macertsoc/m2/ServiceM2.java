package com.g4.macertsoc.m2;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.historique.ServiceHistorique;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.StatutNotificationM2;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.incidents.ChargeurIncident;
import com.g4.macertsoc.integration.ClientCertificationS2;
import com.g4.macertsoc.integration.ClientCertificationS2.AccuseM2;
import com.g4.macertsoc.integration.ClientCertificationS2.DemandeM2;
import com.g4.macertsoc.integration.ClientRegistreIaS1;
import com.g4.macertsoc.persistance.depot.OutboxM2Depot;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.OutboxM2;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.vue.Vues.NotificationM2Vue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * F6 · Notification M2 vers S2 (§10.2, D2, T18) par une <b>outbox</b> : la notification est enregistrée
 * dans la même transaction que la qualification, puis envoyée par une tâche planifiée jusqu'à l'accusé
 * de réception de S2 ({@code reference_s2}).
 * <p>Tentatives à 0 s, 30 s, 1 min, 2 min, 5 min, 10 min, puis toutes les 30 min : 10 au total (≈ 3 h).
 * Ensuite {@code ECHEC} : l'analyste est prévenu (historique) et peut relancer.</p>
 * <p>La classe de risque est lue dans S1 (D10) à chaque tentative tant qu'elle est inconnue ; si S1 ne
 * répond pas, M2 part quand même avec {@code classe_risque: null}.</p>
 */
@Service
public class ServiceM2 {

    /** Délai avant la tentative de rang k (k = 0 … 9). */
    static final List<Duration> PLANNING = List.of(
            Duration.ZERO, Duration.ofSeconds(30), Duration.ofMinutes(1), Duration.ofMinutes(2),
            Duration.ofMinutes(5), Duration.ofMinutes(10), Duration.ofMinutes(30), Duration.ofMinutes(30),
            Duration.ofMinutes(30), Duration.ofMinutes(30));
    public static final int MAX_TENTATIVES = PLANNING.size();
    static final String AUTEUR = "S3";

    private static final Logger log = LoggerFactory.getLogger(ServiceM2.class);

    private final OutboxM2Depot outbox;
    private final ClientCertificationS2 s2;
    private final ClientRegistreIaS1 s1;
    private final ServiceHistorique historique;
    private final Clock horloge;
    private final TransactionTemplate transaction;
    private final ChargeurIncident chargeur;

    public ServiceM2(OutboxM2Depot outbox, ClientCertificationS2 s2, ClientRegistreIaS1 s1,
                     ServiceHistorique historique, Clock horloge, PlatformTransactionManager transactions,
                     ChargeurIncident chargeur) {
        this.outbox = outbox;
        this.chargeur = chargeur;
        this.s2 = s2;
        this.s1 = s1;
        this.historique = historique;
        this.horloge = horloge;
        this.transaction = new TransactionTemplate(transactions);
        this.transaction.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
    }

    /** §10.2 : {@code INCIDENT_IA}, gravité {@code GRAVE} ou {@code CRITIQUE}, et IA identifiée. */
    public static boolean estApplicable(TypeIncident type, Gravite gravite, String iaId) {
        return type == TypeIncident.INCIDENT_IA
                && (gravite == Gravite.GRAVE || gravite == Gravite.CRITIQUE)
                && iaId != null && !iaId.isBlank();
    }

    /**
     * Appelé à la qualification, dans sa transaction : programme M2 si les conditions sont remplies.
     *
     * @return {@code EN_ATTENTE} ou {@code NON_APPLICABLE}
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public StatutNotificationM2 planifier(Incident incident) {
        if (!estApplicable(incident.getType(), incident.getGravite(), incident.getIaId())) {
            incident.setStatutNotificationM2(StatutNotificationM2.NON_APPLICABLE);
            return StatutNotificationM2.NON_APPLICABLE;
        }
        var existante = outbox.findByIncidentId(incident.getId());
        if (existante.isPresent()) {
            return existante.get().getStatut();
        }
        Instant maintenant = horloge.instant();
        outbox.save(new OutboxM2(incident, incident.getNumero(), incident.getIaId().trim(),
                incident.getCertificatId(), null, incident.getGravite(), incident.getEtablissementId(),
                incident.getDateQualification(), resume(incident), maintenant));
        incident.setStatutNotificationM2(StatutNotificationM2.EN_ATTENTE);
        historique.enregistrerAutomatiqueInterne(incident, AUTEUR,
                "Notification M2 programmée vers S2 (IA " + incident.getIaId().trim() + ")");
        return StatutNotificationM2.EN_ATTENTE;
    }

    /** Envoie toutes les notifications {@code EN_ATTENTE} échues ; renvoie le nombre traité. */
    public int envoyerEnAttente() {
        List<Long> aEnvoyer = outbox
                .findByStatutAndProchaineTentativeLeLessThanEqualOrderByProchaineTentativeLeAsc(
                        StatutNotificationM2.EN_ATTENTE, horloge.instant())
                .stream().map(OutboxM2::getId).toList();
        for (Long id : aEnvoyer) {
            try {
                transaction.executeWithoutResult(t -> envoyer(id));
            } catch (RuntimeException e) {
                log.error("Notification M2 {} : erreur inattendue ({})", id, e.getClass().getSimpleName());
            }
        }
        return aEnvoyer.size();
    }

    private void envoyer(Long id) {
        OutboxM2 o = outbox.findById(id).orElse(null);
        if (o == null || o.getStatut() != StatutNotificationM2.EN_ATTENTE) {
            return;
        }
        Instant maintenant = horloge.instant();
        if (o.getClasseRisque() == null) {
            s1.lireIa(o.getIaId()).map(ClientRegistreIaS1.InfoIaS1::classeRisque).ifPresent(o::setClasseRisque);
        }
        Incident incident = o.getIncident();
        int tentative = o.getTentatives() + 1;
        o.setTentatives(tentative);
        o.setDerniereTentativeLe(maintenant);
        o.setModifieLe(maintenant);
        try {
            AccuseM2 accuse = s2.envoyerIncident(new DemandeM2(o.getIncidentNumero(), o.getIaId(),
                    o.getCertificatId(), o.getClasseRisque(), o.getGravite(), o.getEtablissementId(),
                    o.getDateQualification(), o.getResume()));
            o.setReferenceS2(accuse.referenceS2());
            o.setStatut(StatutNotificationM2.ACQUITTE);
            o.setAcquitteLe(maintenant);
            o.setDernierErreur(null);
            incident.setStatutNotificationM2(StatutNotificationM2.ACQUITTE);
            historique.enregistrerAutomatique(incident, AUTEUR,
                    "Notification M2 reçue par S2 (dossier " + accuse.referenceS2() + ")");
        } catch (RuntimeException e) {
            o.setDernierErreur(tronquer(e instanceof ApiException a ? a.getMessage()
                    : e.getClass().getSimpleName(), 500));
            if (tentative >= MAX_TENTATIVES) {
                o.setStatut(StatutNotificationM2.ECHEC);
                incident.setStatutNotificationM2(StatutNotificationM2.ECHEC);
                historique.enregistrerAutomatiqueInterne(incident, AUTEUR,
                        "Notification M2 en échec après " + MAX_TENTATIVES
                                + " tentatives : relance manuelle possible");
            } else {
                o.setProchaineTentativeLe(maintenant.plus(PLANNING.get(tentative)));
            }
            log.warn("Notification M2 de {} : tentative {} échouée", o.getIncidentNumero(), tentative);
        }
    }

    @Transactional(readOnly = true)
    public NotificationM2Vue etat(Incident incident) {
        return outbox.findByIncidentId(incident.getId()).map(NotificationM2Vue::de)
                .orElseGet(NotificationM2Vue::nonApplicable);
    }

    /** {@code GET /incidents/{numero}/notifications-m2} (analyste, administrateur : vue nationale). */
    @Transactional(readOnly = true)
    public NotificationM2Vue etat(String numero) {
        return etat(chargeur.charger(numero));
    }

    /** {@code POST /notifications-m2/renvoi} : uniquement après un {@code ECHEC}. */
    @Transactional
    public NotificationM2Vue renvoyer(String numero, UtilisateurCourant analyste) {
        Incident incident = chargeur.chargerPour(numero, analyste);
        OutboxM2 o = outbox.findByIncidentId(incident.getId())
                .filter(x -> x.getStatut() == StatutNotificationM2.ECHEC)
                .orElseThrow(() -> new ApiException(CodeErreur.TRANSITION_INTERDITE,
                        "Seule une notification M2 en ECHEC peut être relancée."));
        Instant maintenant = horloge.instant();
        o.setStatut(StatutNotificationM2.EN_ATTENTE);
        o.setTentatives(0);
        o.setProchaineTentativeLe(maintenant);
        o.setDernierErreur(null);
        o.setModifieLe(maintenant);
        incident.setStatutNotificationM2(StatutNotificationM2.EN_ATTENTE);
        historique.enregistrerActionInterne(incident, analyste, "Notification M2 relancée vers S2");
        return NotificationM2Vue.de(o);
    }

    private static String resume(Incident i) {
        String r = i.getTitre();
        if (i.getPerimetre() != null && !i.getPerimetre().isBlank()) {
            r += " (" + i.getPerimetre().trim() + ")";
        }
        return tronquer(r, 1000);
    }

    private static String tronquer(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
