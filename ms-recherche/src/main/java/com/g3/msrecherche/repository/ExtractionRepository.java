package com.g3.msrecherche.repository;

import com.g3.msrecherche.entity.Extraction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ExtractionRepository extends JpaRepository<Extraction, Long> {

    List<Extraction> findByProjetIdOrderByDateExtractionDesc(Long projetId);
}
