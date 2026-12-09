package com.g3.msrecherche.repository;

import com.g3.msrecherche.entity.Chercheur;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChercheurRepository extends JpaRepository<Chercheur, String> {
}
