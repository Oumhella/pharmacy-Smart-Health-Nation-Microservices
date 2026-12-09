package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.persistance.entite.HistoriqueIncident;
import org.springframework.data.repository.Repository;

import java.util.List;

/**
 * Dépôt en ajout seul (T2, T8) : aucune méthode de mise à jour ni de suppression n'est exposée
 * sur {@link HistoriqueIncident}.
 */
public interface HistoriqueIncidentDepot extends Repository<HistoriqueIncident, Long> {

    HistoriqueIncident save(HistoriqueIncident entree);

    /** Vue analyste CERT : toutes les entrées par ordre chronologique. */
    List<HistoriqueIncident> findByIncidentIdOrderByDateActionAsc(Long incidentId);

    /** Vue RSSI (§9.8) : les entrées internes (M4, alertes techniques) sont masquées. */
    List<HistoriqueIncident> findByIncidentIdAndInterneFalseOrderByDateActionAsc(Long incidentId);
}

