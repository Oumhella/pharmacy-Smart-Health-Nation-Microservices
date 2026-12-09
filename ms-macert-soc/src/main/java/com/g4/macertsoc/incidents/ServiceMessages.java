package com.g4.macertsoc.incidents;

import com.g4.macertsoc.incident.MachineEtatsIncident;
import com.g4.macertsoc.persistance.depot.MessageIncidentDepot;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.MessageIncident;
import com.g4.macertsoc.securite.RolePlateforme;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.vue.Vues.MessageVue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * F9 · Échanges entre le RSSI de l'établissement et l'analyste CERT sur un incident (T21).
 * Lecture et écriture cloisonnées ; plus aucun message une fois l'incident terminé.
 */
@Service
public class ServiceMessages {

    private final ChargeurIncident chargeur;
    private final MessageIncidentDepot depot;
    private final Clock horloge;

    public ServiceMessages(ChargeurIncident chargeur, MessageIncidentDepot depot, Clock horloge) {
        this.chargeur = chargeur;
        this.depot = depot;
        this.horloge = horloge;
    }

    public record NouveauMessage(
            @NotBlank(message = "Obligatoire.") @Size(max = 4000, message = "4 000 caractères maximum.") String contenu) {
    }

    @Transactional
    public MessageVue envoyer(String numero, NouveauMessage m, UtilisateurCourant u) {
        Incident i = chargeur.chargerPour(numero, u);
        MachineEtatsIncident.exigerNonTermine(i.getStatut());
        Instant maintenant = horloge.instant();
        RolePlateforme role = u.estAnalyste() ? RolePlateforme.ANALYSTE_CERT : RolePlateforme.DECLARANT_HOPITAL;
        MessageIncident message = depot.save(new MessageIncident(i, u.uid(), role, m.contenu().trim(), maintenant));
        return MessageVue.de(message);
    }

    @Transactional(readOnly = true)
    public List<MessageVue> lister(String numero, UtilisateurCourant u) {
        Incident i = chargeur.chargerPour(numero, u);
        return depot.findByIncidentIdOrderByCreeLeAsc(i.getId()).stream().map(MessageVue::de).toList();
    }
}
