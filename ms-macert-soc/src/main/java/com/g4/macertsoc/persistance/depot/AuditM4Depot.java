package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.persistance.entite.AuditM4;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AuditM4Depot extends JpaRepository<AuditM4, Long> {

    Optional<AuditM4> findByAuditId(String auditId);

    List<AuditM4> findByIncidentIdOrderByLanceLeDesc(Long incidentId);

    /** T34 : résultats d'enquête conservés 1 an après la clôture de l'incident (§16). */
    long deleteByIncidentDateClotureBefore(Instant limite);

    long countByIncidentIdIn(Collection<Long> incidentIds);
}
