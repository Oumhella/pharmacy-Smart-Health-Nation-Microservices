package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.persistance.entite.PieceJointe;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PieceJointeDepot extends JpaRepository<PieceJointe, Long> {

    Optional<PieceJointe> findByIdentifiant(String identifiant);

    List<PieceJointe> findByIncidentIdOrderByAjouteeLeAsc(Long incidentId);

    long countByIncidentId(Long incidentId);
}

