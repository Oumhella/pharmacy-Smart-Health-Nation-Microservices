package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.persistance.entite.DecisionS2Recue;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DecisionS2RecueDepot extends JpaRepository<DecisionS2Recue, Long> {

    List<DecisionS2Recue> findByIncidentIdOrderByDateDecisionDesc(Long incidentId);
}

