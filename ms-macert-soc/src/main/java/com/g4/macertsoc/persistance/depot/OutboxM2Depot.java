package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.incident.StatutNotificationM2;
import com.g4.macertsoc.persistance.entite.OutboxM2;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OutboxM2Depot extends JpaRepository<OutboxM2, Long> {

    Optional<OutboxM2> findByIncidentId(Long incidentId);

    Optional<OutboxM2> findByIncidentNumero(String incidentNumero);

    List<OutboxM2> findByStatutAndProchaineTentativeLeLessThanEqualOrderByProchaineTentativeLeAsc(
            StatutNotificationM2 statut, Instant maintenant);

    long countByStatutAndAcquitteLeAfter(StatutNotificationM2 statut, Instant depuis);
}
