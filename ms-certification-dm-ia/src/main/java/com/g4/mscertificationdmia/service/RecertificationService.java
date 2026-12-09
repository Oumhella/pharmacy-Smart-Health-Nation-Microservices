package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.DossierDocument;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.domain.RegistryEntry;
import com.g4.mscertificationdmia.domain.RegistryStatus;
import com.g4.mscertificationdmia.persistence.DocumentRepository;
import com.g4.mscertificationdmia.persistence.DossierRepository;
import com.g4.mscertificationdmia.persistence.RegistryEntryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Re-certification (spec 4.3): a RECERTIFICATION dossier linked to the previous one, created directly in
 * IN_EVALUATION, documents carried over. Used by the daily job (due entries) and by the manual endpoint, which is
 * also the only way out of a suspension (spec 5.2). Makes no outgoing call.
 */
@Service
public class RecertificationService {

    private static final Logger log = LoggerFactory.getLogger(RecertificationService.class);

    private final RegistryEntryRepository registry;
    private final DossierRepository dossiers;
    private final DocumentRepository documents;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final Clock clock;

    public RecertificationService(RegistryEntryRepository registry, DossierRepository dossiers,
                                  DocumentRepository documents, AuditService audit, TransactionTemplate tx, Clock clock) {
        this.registry = registry;
        this.dossiers = dossiers;
        this.documents = documents;
        this.audit = audit;
        this.tx = tx;
        this.clock = clock;
    }

    /** Scheduler: one transaction per due entry; returns true if a dossier was created. Never throws for "already done". */
    public boolean startScheduled(UUID entryId) {
        try {
            return Boolean.TRUE.equals(tx.execute(s -> {
                RegistryEntry entry = registry.findByIdForUpdate(entryId).orElse(null);
                if (entry == null || entry.getStatus() != RegistryStatus.CERTIFIED
                        || entry.getNextRecertificationAt() == null
                        || entry.getNextRecertificationAt().isAfter(LocalDate.now(clock))) {
                    return false;
                }
                LocalDate due = entry.getNextRecertificationAt();
                if (dossiers.existsByRecertEntryIdAndRecertDueDate(entry.getId(), due)
                        || dossiers.existsByAiIdAndStatusNotIn(entry.getAiId(), DossierStatus.terminalStatuses())) {
                    return false;                                   // idempotent: already started
                }
                return create(entry, due, "SCHEDULED").isPresent();
            }));
        } catch (DataIntegrityViolationException e) {
            return false;                                           // a concurrent run created it first (uq_recert)
        }
    }

    /** Manual re-certification by an agent or a committee member (202). 404 unknown AI, 409 dossier already active. */
    public CertificationDossier startManual(String aiId) {
        try {
            return tx.execute(s -> {
                RegistryEntry entry = registry.findByAiIdForUpdate(aiId).orElseThrow(() ->
                        new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This AI is not in the registry."));
                LocalDate today = LocalDate.now(clock);
                if (dossiers.existsByAiIdAndStatusNotIn(entry.getAiId(), DossierStatus.terminalStatuses())
                        || dossiers.existsByRecertEntryIdAndRecertDueDate(entry.getId(), today)) {
                    throw activeExists();
                }
                return create(entry, today, "MANUAL").orElseThrow(() -> new ApiException(HttpStatus.CONFLICT,
                        "NO_CERTIFIED_DOSSIER", "No certified dossier was found to carry over."));
            });
        } catch (DataIntegrityViolationException e) {
            throw activeExists();
        }
    }

    private Optional<CertificationDossier> create(RegistryEntry entry, LocalDate dueDate, String trigger) {
        Optional<CertificationDossier> previous =
                dossiers.findFirstByAiIdAndStatusOrderByClosedAtDesc(entry.getAiId(), DossierStatus.CERTIFIED);
        if (previous.isEmpty()) {
            log.error("Registry entry {} has no CERTIFIED dossier to carry over", entry.getId());
            return Optional.empty();
        }
        CertificationDossier recert = dossiers.saveAndFlush(
                CertificationDossier.recertificationFor(entry, previous.get(), dueDate));
        int carried = 0;
        for (DossierDocument doc : documents.findByDossierIdAndDeletedAtIsNullOrderByUploadedAtAsc(previous.get().getId())) {
            documents.save(DossierDocument.carryOver(doc, recert.getId()));
            carried++;
        }
        audit.record(AuditAction.RECERTIFICATION_STARTED, "DOSSIER", recert.getId(), Map.of(
                "to", DossierStatus.IN_EVALUATION.name(), "trigger", trigger, "aiId", entry.getAiId(),
                "previousDossierId", previous.get().getId().toString(), "dueDate", dueDate.toString(),
                "documentsCarriedOver", carried));
        return Optional.of(recert);
    }

    private static ApiException activeExists() {
        return new ApiException(HttpStatus.CONFLICT, "ACTIVE_DOSSIER_EXISTS",
                "An active dossier (or a re-certification for today) already exists for this AI.");
    }
}
