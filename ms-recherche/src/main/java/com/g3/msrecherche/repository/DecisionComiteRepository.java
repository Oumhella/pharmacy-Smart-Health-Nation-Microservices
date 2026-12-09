package com.g3.msrecherche.repository;

import com.g3.msrecherche.entity.DecisionComite;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DecisionComiteRepository extends JpaRepository<DecisionComite, Long> {

    List<DecisionComite> findByProjetIdOrderByDateDecisionDesc(Long projetId);
}
