package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.persistance.entite.Referent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReferentDepot extends JpaRepository<Referent, Long> {

    List<Referent> findByUid(String uid);

    Optional<Referent> findByUidAndService(String uid, String service);

    List<Referent> findAllByOrderByGroupeAscServiceAscSuppleantAsc();

    void deleteByUid(String uid);
}

