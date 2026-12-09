package com.g4.macertsoc.m2;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.historique.ServiceHistorique;
import com.g4.macertsoc.incident.DecisionS2;
import com.g4.macertsoc.incidents.ChargeurIncident;
import com.g4.macertsoc.persistance.depot.DecisionS2RecueDepot;
import com.g4.macertsoc.persistance.depot.OutboxM2Depot;
import com.g4.macertsoc.persistance.entite.DecisionS2Recue;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.OutboxM2;
import com.g4.macertsoc.securite.UtilisateurCourant;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * T20 · Retour de S2 (§10.5, D18) : décision du comité de certification sur le certificat de l'IA visée
 * par une notification M2. Plusieurs envois sont acceptés ; le dernier (par {@code date_decision}) fait foi.
 * Le statut de l'incident ne change pas.
 */
@Service
public class ServiceDecisionsS2 {

    private final ChargeurIncident chargeur;
    private final OutboxM2Depot outbox;
    private final DecisionS2RecueDepot depot;
    private final ServiceHistorique historique;
    private final Clock horloge;

    public ServiceDecisionsS2(ChargeurIncident chargeur, OutboxM2Depot outbox, DecisionS2RecueDepot depot,
                              ServiceHistorique historique, Clock horloge) {
        this.chargeur = chargeur;
        this.outbox = outbox;
        this.depot = depot;
        this.historique = historique;
        this.horloge = horloge;
    }

    public record DemandeDecision(
            @NotBlank(message = "Obligatoire.") @Size(max = 64, message = "64 caractères maximum.") String referenceS2,
            @NotBlank(message = "Obligatoire.") @Size(max = 64, message = "64 caractères maximum.") String iaId,
            @Size(max = 64, message = "64 caractères maximum.") String certificatId,
            @NotNull(message = "Obligatoire.") DecisionS2 decision,
            @NotNull(message = "Obligatoire.") Instant dateDecision,
            @Size(max = 2000, message = "2 000 caractères maximum.") String commentaire) {
    }

    public record DecisionEnregistree(String numero, DecisionS2 decisionS2) {
    }

    @Transactional
    public DecisionEnregistree recevoir(String numero, DemandeDecision d, UtilisateurCourant s2) {
        Incident i = chargeur.charger(numero);
        OutboxM2 notification = outbox.findByIncidentId(i.getId()).orElse(null);
        String reference = d.referenceS2().trim();
        if (notification == null || !reference.equals(notification.getReferenceS2())) {
            throw new ApiException(CodeErreur.REFERENCE_S2_INCONNUE,
                    "La reference_s2 ne correspond à aucun accusé de réception M2 de cet incident.");
        }
        if (!d.iaId().trim().equals(notification.getIaId())) {
            throw ApiException.validation("ia_id", "Ne correspond pas à l'IA notifiée pour cet incident.");
        }
        Instant maintenant = horloge.instant();
        depot.save(new DecisionS2Recue(i, reference, d.iaId().trim(), nettoyer(d.certificatId()), d.decision(),
                d.dateDecision(), nettoyer(d.commentaire()), maintenant, s2.sub()));
        historique.enregistrerAutomatique(i, s2.sub(), "Décision de S2 sur le certificat de " + d.iaId().trim()
                + " : " + d.decision() + " (dossier " + reference + ")");
        List<DecisionS2Recue> toutes = depot.findByIncidentIdOrderByDateDecisionDesc(i.getId());
        return new DecisionEnregistree(i.getNumero(), toutes.get(0).getDecision());
    }

    private static String nettoyer(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
