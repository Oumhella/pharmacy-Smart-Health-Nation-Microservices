package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.persistance.entite.Incident;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface IncidentDepot extends JpaRepository<Incident, Long>, JpaSpecificationExecutor<Incident> {

    Optional<Incident> findByNumero(String numero);

    /** F5 (T17) : incidents encore DECLARE dont l'échéance de qualification est dépassée. */
    List<Incident> findByStatutAndEnRetardFalseAndEcheanceQualificationBefore(StatutIncident statut, Instant limite);

    /** T34 : incidents éligibles à la purge après 5 ans. */
    List<Incident> findByCreeLeBefore(Instant limite);

    /* Indicateurs (T27) et statistiques de supervision (T41) */

    List<Incident> findByDateDeclarationGreaterThanEqual(Instant depuis);

    List<Incident> findByDateQualificationGreaterThanEqual(Instant depuis);

    long countByStatut(StatutIncident statut);

    long countByStatutAndEcheanceQualificationBefore(StatutIncident statut, Instant limite);
}
