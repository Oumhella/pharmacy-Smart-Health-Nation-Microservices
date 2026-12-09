package com.g4.mscertificationdmia.persistence;

import com.g4.mscertificationdmia.domain.DocType;
import com.g4.mscertificationdmia.domain.DossierDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<DossierDocument, UUID> {

    List<DossierDocument> findByDossierIdAndDeletedAtIsNullOrderByUploadedAtAsc(UUID dossierId);

    Optional<DossierDocument> findByIdAndDossierIdAndDeletedAtIsNull(UUID id, UUID dossierId);

    @Query("select distinct d.docType from DossierDocument d where d.dossierId = :dossierId and d.deletedAt is null")
    List<DocType> findActiveDocTypes(@Param("dossierId") UUID dossierId);
}
