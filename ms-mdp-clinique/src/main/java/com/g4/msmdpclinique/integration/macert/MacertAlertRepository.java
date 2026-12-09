package com.g4.msmdpclinique.integration.macert;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MacertAlertRepository extends MongoRepository<MacertAlert, String> {

    List<MacertAlert> findByStatusAndNextAttemptAtLessThanEqualOrderByCreatedAtAsc(MacertAlert.Status status,
            Instant due);

    boolean existsByCompteUidAndTypeAndCreatedAtAfter(String compteUid, String type, Instant after);

    Optional<MacertAlert> findFirstByCompteUidAndTypeOrderByCreatedAtDesc(String compteUid, String type);
}
