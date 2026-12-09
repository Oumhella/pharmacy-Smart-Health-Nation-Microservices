package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.fhir.mapper.DocumentReferenceMapper;
import com.g4.msmdpclinique.integration.minio.MinioStorageService;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.security.PermissionMatrix;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.ConflictException;
import com.g4.msmdpclinique.web.dto.fhir.FhirDocumentReference;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

/**
 * POST DocumentReference: attaches an uploaded file to its consultation. The file must already be in MinIO
 * ({@link FileWriteService}), under the folder of this very patient and consultation, and not yet attached.
 * Only the consultation's assigned doctor may do it, on a consultation that is not cancelled. Attached
 * documents are append-only.
 */
@Service
public class DocumentReferenceWriteService {

    /** Each lost race means another write got through, so this is far above any realistic contention. */
    private static final int MAX_ATTEMPTS = 10;

    private final DocumentReferenceMapper mapper;
    private final ConsultationRepository consultations;
    private final MongoOperations mongo;
    private final MinioStorageService storage;
    private final AuditEventService audit;
    private final DossierPublicationService dossierPublication;

    public DocumentReferenceWriteService(DocumentReferenceMapper mapper, ConsultationRepository consultations,
                                         MongoOperations mongo, MinioStorageService storage, AuditEventService audit,
                                         DossierPublicationService dossierPublication) {
        this.mapper = mapper;
        this.consultations = consultations;
        this.mongo = mongo;
        this.storage = storage;
        this.audit = audit;
        this.dossierPublication = dossierPublication;
    }

    public record Recorded(Consultation.AttachedDocument document, String consultationId, String patientId) {
    }

    /** The caller has already passed {@code PermissionMatrixFilter}. */
    public Recorded create(FhirDocumentReference payload, AuthenticatedUser caller) {
        Consultation.AttachedDocument draft = mapper.fromFhir(payload);
        String consultationId = mapper.encounterId(payload);
        String patientId = mapper.patientId(payload);
        ClinicalWrite write = new ClinicalWrite(audit, caller, PermissionMatrix.Operation.DOCUMENT_REFERENCE_CREATE,
                "DocumentReference", "documentreference.write");

        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Consultation current = write.requireWritableConsultation(consultations, consultationId, patientId);
            // The folder is what ties a file to a patient: another patient's file must not be attachable here.
            if (!draft.storageKey().startsWith(FileWriteService.keyPrefix(current.patientId(), current.id()))) {
                throw write.refused(current.patientId(), "storage_key_mismatch", new BadRequestException(
                        "Le fichier doit se trouver sous " + FileWriteService.keyPrefix(current.patientId(),
                                current.id()) + " (envoyez-le d'abord avec POST /files)."));
            }
            if (!storage.exists(draft.storageKey())) {
                throw write.refused(current.patientId(), "file_not_uploaded", new BadRequestException(
                        "Aucun fichier à cette clé : envoyez-le d'abord avec POST /files."));
            }
            if (alreadyAttached(current, draft.storageKey())) {
                throw write.refused(current.patientId(), "file_already_attached", new ConflictException(
                        "Ce fichier est déjà référencé par un document de cette consultation."));
            }

            Consultation.AttachedDocument document = new Consultation.AttachedDocument(
                    SubResourceId.next("doc", current.id(), existingIds(current)), draft.type(), draft.format(),
                    draft.storageKey(), Instant.now().truncatedTo(ChronoUnit.MILLIS), caller.inpe(),
                    draft.description());
            if (append(current, document, caller)) {
                write.succeeded(AuditEventService.ACTION_CREATE, document.id(), current.patientId(),
                        "documentreference_created");
                dossierPublication.publishIfConsented(current.patientId());
                return new Recorded(document, current.id(), current.patientId());
            }
        }
        throw write.refused(patientId, "concurrent_update",
                new ConflictException("La consultation a été modifiée entre-temps. Réessayez."));
    }

    /**
     * One atomic {@code $push}, never a save of the whole document. The conditions are repeated in the write:
     * same status, same doctor, and the new id and the file still unused. False when a concurrent write got in
     * first.
     */
    private boolean append(Consultation current, Consultation.AttachedDocument document, AuthenticatedUser caller) {
        Criteria stillAllowed = Criteria.where("_id").is(current.id())
                .and("status").is(current.status())
                .and("doctor.inpe").is(caller.inpe())
                .and("attached_documents.id").ne(document.id())
                .and("attached_documents.storage_key").ne(document.storageKey());
        return mongo.updateFirst(Query.query(stillAllowed), new Update().push("attached_documents", document),
                Consultation.class).getModifiedCount() == 1;
    }

    private static boolean alreadyAttached(Consultation consultation, String storageKey) {
        return consultation.attachedDocuments() != null && consultation.attachedDocuments().stream()
                .filter(Objects::nonNull)
                .anyMatch(document -> storageKey.equals(document.storageKey()));
    }

    private static List<String> existingIds(Consultation consultation) {
        return consultation.attachedDocuments() == null ? List.of() : consultation.attachedDocuments().stream()
                .filter(Objects::nonNull)
                .map(Consultation.AttachedDocument::id)
                .toList();
    }
}
