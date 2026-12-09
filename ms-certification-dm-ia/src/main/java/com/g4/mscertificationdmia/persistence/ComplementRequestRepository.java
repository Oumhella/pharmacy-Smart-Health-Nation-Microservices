package com.g4.mscertificationdmia.persistence;

import com.g4.mscertificationdmia.domain.ComplementRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ComplementRequestRepository extends JpaRepository<ComplementRequest, UUID> {

    List<ComplementRequest> findByDossierIdOrderByRoundAsc(UUID dossierId);

    Optional<ComplementRequest> findFirstByDossierIdAndAnsweredAtIsNullOrderByRoundDesc(UUID dossierId);

    /** Unanswered complements past their deadline (ComplementExpiryJob). */
    List<ComplementRequest> findByAnsweredAtIsNullAndDueAtBefore(Instant now);

    List<ComplementRequest> findByDossierIdIn(Collection<UUID> dossierIds);
}
