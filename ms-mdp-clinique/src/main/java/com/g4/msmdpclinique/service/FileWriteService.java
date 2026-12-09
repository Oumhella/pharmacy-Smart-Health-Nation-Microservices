package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.fhir.mapper.DocumentReferenceMapper;
import com.g4.msmdpclinique.fhir.mapper.EncounterMapper;
import com.g4.msmdpclinique.integration.minio.MinioStorageService;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.security.PermissionMatrix;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.ConflictException;
import com.g4.msmdpclinique.web.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Pattern;

/**
 * POST /files: the bytes of an attachment, into MinIO, under a key that S4 makes up
 * ({@code patient-{id}/consult-{id}/{filename}}, conventions.md §7). The upload does not change the dossier: the
 * file belongs to it only once a DocumentReference points at it ({@link DocumentReferenceWriteService}). Only the
 * consultation's assigned doctor may upload, on a consultation that is not cancelled.
 */
@Service
public class FileWriteService {

    private static final Pattern UNSAFE = Pattern.compile("[^A-Za-z0-9._-]");
    private static final int MAX_FILENAME = 120;

    private final PatientReadService patients;
    private final ConsultationRepository consultations;
    private final MinioStorageService storage;
    private final AuditEventService audit;

    public FileWriteService(PatientReadService patients, ConsultationRepository consultations,
                            MinioStorageService storage, AuditEventService audit) {
        this.patients = patients;
        this.consultations = consultations;
        this.storage = storage;
        this.audit = audit;
    }

    /** The caller has already passed {@code PermissionMatrixFilter}. Returns the key the file was stored under. */
    public String upload(MultipartFile file, String patientIdOrIns, String encounter, AuthenticatedUser caller) {
        // Malformed requests first, as for the JSON writes: nothing is looked up for them, nothing is audited.
        String contentType = requireAcceptedFile(file);
        String filename = safeFilename(file.getOriginalFilename());
        String consultationId = EncounterMapper.idOrNull(encounter);
        if (consultationId == null) {
            throw new BadRequestException("encounter est obligatoire (identifiant de la consultation).");
        }
        if (patientIdOrIns == null || patientIdOrIns.isBlank()) {
            throw new BadRequestException("patient est obligatoire (identifiant ou INS du patient).");
        }

        ClinicalWrite write = new ClinicalWrite(audit, caller, PermissionMatrix.Operation.FILES_WRITE,
                "DocumentReference", "files.write");
        Patient patient = patients.findByIdOrIns(patientIdOrIns.trim()).orElse(null);
        if (patient == null) {
            throw write.refused(null, "patient_not_found", new NotFoundException("Patient introuvable."));
        }
        Consultation consultation = write.requireWritableConsultation(consultations, consultationId, patient.id());

        String key = keyOf(patient.id(), consultation.id(), filename);
        if (storage.exists(key)) {
            throw write.refused(patient.id(), "file_already_exists", new ConflictException(
                    "Un fichier de ce nom existe déjà dans cette consultation : renommez-le."));
        }
        try (InputStream content = file.getInputStream()) {
            storage.store(key, content, file.getSize(), contentType);
        } catch (IOException e) {
            throw new IllegalStateException("Impossible de lire le fichier reçu.", e);
        }
        write.succeeded(AuditEventService.ACTION_CREATE, key, patient.id(), "file_uploaded");
        return key;
    }

    /** The key of an attached file, which a DocumentReference of that patient and consultation must carry. */
    public static String keyPrefix(String patientId, String consultationId) {
        return "patient-" + patientId + "/consult-" + consultationId + "/";
    }

    private static String keyOf(String patientId, String consultationId, String filename) {
        return keyPrefix(patientId, consultationId) + filename;
    }

    /** The content type of a non-empty file of an accepted format. */
    private static String requireAcceptedFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("file est obligatoire et ne peut pas être vide.");
        }
        String contentType = file.getContentType();
        if (DocumentReferenceMapper.formatOf(contentType) == null) {
            throw new BadRequestException(
                    "Le fichier doit être de type application/pdf, application/dicom, image/jpeg ou image/png.");
        }
        return contentType.split(";")[0].trim().toLowerCase();
    }

    /**
     * The last segment of the name the client gave, with anything but letters, digits, dot, hyphen and underscore
     * replaced: the name ends up in a storage key and in a URL, and must not climb out of its folder.
     */
    static String safeFilename(String original) {
        if (original == null) {
            throw new BadRequestException("Le fichier doit avoir un nom.");
        }
        String name = original.substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1).trim();
        name = UNSAFE.matcher(name).replaceAll("_");
        if (name.length() > MAX_FILENAME) {
            name = name.substring(name.length() - MAX_FILENAME);
        }
        if (name.isBlank() || name.startsWith(".") || name.contains("..")) {
            throw new BadRequestException("Le nom du fichier n'est pas valide.");
        }
        return name;
    }
}
