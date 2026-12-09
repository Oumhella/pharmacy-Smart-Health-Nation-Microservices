package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.persistance.entite.MessageIncident;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MessageIncidentDepot extends JpaRepository<MessageIncident, Long> {

    List<MessageIncident> findByIncidentIdOrderByCreeLeAsc(Long incidentId);
}

