package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.persistance.entite.Recommandation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.g4.macertsoc.incident.StatutRecommandation;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RecommandationDepot
        extends JpaRepository<Recommandation, Long>, JpaSpecificationExecutor<Recommandation> {

    Optional<Recommandation> findByIdentifiant(String identifiant);

    List<Recommandation> findByIncidentIdOrderByCreeLeAsc(Long incidentId);

    List<Recommandation> findByIncidentIdIn(Collection<Long> incidentIds);

    long countByStatut(StatutRecommandation statut);

    long countByStatutAndConfirmeLeAfter(StatutRecommandation statut, Instant depuis);
}
