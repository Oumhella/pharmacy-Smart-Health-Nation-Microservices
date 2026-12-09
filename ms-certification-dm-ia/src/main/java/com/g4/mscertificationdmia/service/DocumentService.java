package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.audit.AuditAction;
import com.g4.mscertificationdmia.audit.AuditService;
import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.DocType;
import com.g4.mscertificationdmia.domain.DossierDocument;
import com.g4.mscertificationdmia.domain.DossierStateException;
import com.g4.mscertificationdmia.persistence.DocumentRepository;
import com.g4.mscertificationdmia.persistence.DossierRepository;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.storage.StorageException;
import com.g4.mscertificationdmia.storage.StorageKeys;
import com.g4.mscertificationdmia.storage.StorageService;
import com.g4.mscertificationdmia.storage.StorageService.Bucket;
import com.g4.mscertificationdmia.storage.StoredObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    /** A verified stream. The caller must close it (the HTTP layer does). */
    public record DocumentContent(DossierDocument document, InputStream stream) {}

    private final DossierRepository dossiers;
    private final DocumentRepository documents;
    private final StorageService storage;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final long maxBytes;

    public DocumentService(DossierRepository dossiers, DocumentRepository documents, StorageService storage,
                           AuditService audit, TransactionTemplate tx,
                           @Value("${s2.documents.max-upload-mb:50}") int maxUploadMb) {
        this.dossiers = dossiers;
        this.documents = documents;
        this.storage = storage;
        this.audit = audit;
        this.tx = tx;
        this.maxBytes = maxUploadMb * 1024L * 1024L;
    }

    // ---------------------------------------------------------------- upload

    /**
     * Owner only, editable states only. The object is stored first and the row second; if the
     * transaction fails the object is removed again. The state is checked a first time to avoid
     * uploading a large file for nothing, and a second time under the dossier lock.
     * 404 not the owner, 409 state, 400/413/415 file rules.
     */
    public DossierDocument upload(UUID dossierId, DocType docType, MultipartFile file, CurrentUser user) {
        tx.executeWithoutResult(s -> requireEditable(ownedDossier(dossierId, user)));

        String fileName = UploadPolicy.cleanFileName(file == null ? null : file.getOriginalFilename());
        String contentType = UploadPolicy.validate(file, fileName, maxBytes);

        UUID documentId = UUID.randomUUID();
        String key = StorageKeys.document(dossierId, documentId, fileName);
        StoredObject stored;
        try (InputStream in = file.getInputStream()) {
            stored = storage.put(Bucket.DOCUMENTS, key, in, file.getSize(), contentType);
        } catch (IOException e) {
            throw new StorageException("Cannot read the uploaded file", e);
        }

        try {
            return tx.execute(s -> {
                requireEditable(lockedOwnedDossier(dossierId, user));
                DossierDocument doc = documents.save(DossierDocument.create(
                        documentId, dossierId, docType, fileName, contentType, stored, user.uid()));
                audit.record(AuditAction.DOCUMENT_UPLOADED, "DOCUMENT", documentId, Map.of(
                        "dossierId", dossierId.toString(), "docType", docType.name(),
                        "sizeBytes", stored.sizeBytes(), "sha256", stored.sha256()));
                return doc;
            });
        } catch (RuntimeException e) {
            removeQuietly(key);
            throw e;
        }
    }

    // ---------------------------------------------------------------- reads

    @Transactional(readOnly = true)
    public List<DossierDocument> list(UUID dossierId, CurrentUser user) {
        readableDossier(dossierId, user);
        return documents.findByDossierIdAndDeletedAtIsNullOrderByUploadedAtAsc(dossierId);
    }

    /**
     * Owner, agents and committee. The download is audited, then the object's SHA-256 is verified
     * BEFORE any byte is sent (a corrupted object gives a clean 500, never a half-sent file).
     */
    public DocumentContent download(UUID dossierId, UUID documentId, CurrentUser user) {
        DossierDocument doc = tx.execute(s -> {
            readableDossier(dossierId, user);
            DossierDocument found = activeDocument(documentId, dossierId);
            audit.record(AuditAction.DOCUMENT_DOWNLOADED, "DOCUMENT", documentId, Map.of(
                    "dossierId", dossierId.toString(), "docType", found.getDocType().name()));
            return found;
        });
        InputStream stream = storage.openVerified(Bucket.DOCUMENTS, doc.getStorageKey(), doc.getSha256());
        return new DocumentContent(doc, stream);
    }

    // ---------------------------------------------------------------- delete

    /** Owner only, editable states only. Soft delete in the database, then the object is removed. */
    public void delete(UUID dossierId, UUID documentId, CurrentUser user) {
        String key = tx.execute(s -> {
            requireEditable(lockedOwnedDossier(dossierId, user));
            DossierDocument doc = activeDocument(documentId, dossierId);
            doc.markDeleted();
            audit.record(AuditAction.DOCUMENT_DELETED, "DOCUMENT", documentId, Map.of(
                    "dossierId", dossierId.toString(), "docType", doc.getDocType().name(),
                    "sha256", doc.getSha256()));
            return doc.getStorageKey();
        });
        removeQuietly(key);
    }

    // ---------------------------------------------------------------- helpers

    private CertificationDossier ownedDossier(UUID id, CurrentUser user) {
        CertificationDossier d = dossiers.findById(id).orElseThrow(DocumentService::notFound);
        user.requireOwner(d.getOwnerUid());
        return d;
    }

    private CertificationDossier lockedOwnedDossier(UUID id, CurrentUser user) {
        CertificationDossier d = dossiers.findByIdForUpdate(id).orElseThrow(DocumentService::notFound);
        user.requireOwner(d.getOwnerUid());
        return d;
    }

    private CertificationDossier readableDossier(UUID id, CurrentUser user) {
        CertificationDossier d = dossiers.findById(id).orElseThrow(DocumentService::notFound);
        user.requireOwnerOrStaff(d.getOwnerUid());
        return d;
    }

    private DossierDocument activeDocument(UUID documentId, UUID dossierId) {
        return documents.findByIdAndDossierIdAndDeletedAtIsNull(documentId, dossierId)
                .orElseThrow(DocumentService::notFound);
    }

    private static void requireEditable(CertificationDossier dossier) {
        if (!dossier.getStatus().isEditable()) {
            throw new DossierStateException("Documents can only be edited in DRAFT or COMPLEMENT_REQUESTED.");
        }
    }

    private void removeQuietly(String key) {
        try {
            storage.delete(Bucket.DOCUMENTS, key);
        } catch (RuntimeException e) {
            log.warn("Could not remove object {} from storage; it stays as an orphan", key);
        }
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found.");
    }
}
