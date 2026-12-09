package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.persistance.entite.SourceAutorisee;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SourceAutoriseeDepot extends JpaRepository<SourceAutorisee, Long> {

    Optional<SourceAutorisee> findByService(String service);

    List<SourceAutorisee> findAllByOrderByGroupeAscServiceAsc();

    /**
     * Date de la dernière alerte reçue (T10), écrite sans passer par la version de l'entité : des alertes
     * simultanées d'une même source ne provoquent jamais de conflit de version.
     */
    @Modifying(flushAutomatically = true)
    @Query("update SourceAutorisee s set s.derniereAlerte = :date where s.service = :service")
    int noterDerniereAlerte(@Param("service") String service, @Param("date") Instant date);
}
