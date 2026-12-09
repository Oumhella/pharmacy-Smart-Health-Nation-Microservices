package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.persistance.entite.EvenementSecurite;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EvenementSecuriteDepot
        extends JpaRepository<EvenementSecurite, Long>, JpaSpecificationExecutor<EvenementSecurite> {

    Optional<EvenementSecurite> findByEvenementId(String evenementId);

    Optional<EvenementSecurite> findByEvenementIdAndSource(String evenementId, String source);

    List<EvenementSecurite> findByIncidentIdOrderByRecuLeAsc(Long incidentId);

    /** Regroupement §11.5 (T12) : même {@code compte_uid} dans la fenêtre de 2 h, incident non terminé. */
    Optional<EvenementSecurite> findFirstByCompteUidAndRecuLeAfterAndIncidentStatutNotInOrderByRecuLeDesc(
            String compteUid, Instant depuis, Collection<StatutIncident> statutsTermines);

    /** Regroupement §11.5 (T12) : même {@code cible} identifiée dans la fenêtre de 2 h, incident non terminé. */
    Optional<EvenementSecurite> findFirstByCibleAndRecuLeAfterAndIncidentStatutNotInOrderByRecuLeDesc(
            String cible, Instant depuis, Collection<StatutIncident> statutsTermines);

    long countBySourceAndRecuLeAfter(String source, Instant depuis);
}
