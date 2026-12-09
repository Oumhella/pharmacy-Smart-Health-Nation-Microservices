package com.g4.macertsoc.incidents;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.persistance.depot.IncidentDepot;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.securite.Cloisonnement;
import com.g4.macertsoc.securite.UtilisateurCourant;
import org.springframework.stereotype.Component;

/**
 * Chargement d'un incident par son numéro, avec le cloisonnement (§16) : un incident inexistant ou hors
 * périmètre renvoie le même {@code 404 INCIDENT_INCONNU}, pour ne pas révéler son existence.
 */
@Component
public class ChargeurIncident {

    private final IncidentDepot depot;
    private final Cloisonnement cloisonnement;

    public ChargeurIncident(IncidentDepot depot, Cloisonnement cloisonnement) {
        this.depot = depot;
        this.cloisonnement = cloisonnement;
    }

    /** Sans contrôle d'utilisateur (appels système : S2, tâches planifiées). */
    public Incident charger(String numero) {
        if (numero == null || numero.isBlank()) {
            throw ApiException.incidentInconnu(String.valueOf(numero));
        }
        return depot.findByNumero(numero.trim()).orElseThrow(() -> ApiException.incidentInconnu(numero.trim()));
    }

    /** Pour un utilisateur : analyste (tout), RSSI (son établissement actif). */
    public Incident chargerPour(String numero, UtilisateurCourant u) {
        Incident incident = charger(numero);
        cloisonnement.verifierAccesIncident(u, incident.getNumero(), incident.getEtablissementId());
        return incident;
    }
}
