package com.g4.macertsoc.persistance.depot;

import com.g4.macertsoc.persistance.entite.CleIdempotence;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

public interface CleIdempotenceDepot extends JpaRepository<CleIdempotence, Long> {

    Optional<CleIdempotence> findByAppelantSubAndCle(String appelantSub, String cle);

    long deleteByExpireLeBefore(Instant maintenant);
}

