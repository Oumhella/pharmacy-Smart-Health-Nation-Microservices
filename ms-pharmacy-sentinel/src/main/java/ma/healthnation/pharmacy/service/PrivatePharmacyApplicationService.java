package ma.healthnation.pharmacy.service;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ma.healthnation.pharmacy.dto.PharmacyDto;
import ma.healthnation.pharmacy.dto.PharmacyIntegrationRequest;
import ma.healthnation.pharmacy.dto.PublicPharmacyCreateRequest;
import ma.healthnation.pharmacy.entity.PharmacyEntity;
import ma.healthnation.pharmacy.entity.PharmacySector;
import ma.healthnation.pharmacy.integration.G1PharmacistDirectory;
import ma.healthnation.pharmacy.repository.PharmacyAssignmentRepository;
import ma.healthnation.pharmacy.repository.PrivatePharmacyApplicationRepository;
import ma.healthnation.pharmacy.repository.PrivatePharmacyApplicationRepository.Application;
import ma.healthnation.pharmacy.repository.PrivatePharmacyApplicationRepository.Summary;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PrivatePharmacyApplicationService {
    private static final Set<String> STATUSES = Set.of("RECEIVED", "UNDER_REVIEW", "APPROVED", "REJECTED");

    private final PrivatePharmacyApplicationRepository applications;
    private final ObjectMapper objectMapper;
    private final PharmacyService pharmacies;
    private final PharmacyAssignmentRepository assignments;
    private final G1PharmacistDirectory g1;

    public PrivatePharmacyApplicationService(PrivatePharmacyApplicationRepository applications,
                                             ObjectMapper objectMapper, PharmacyService pharmacies,
                                             PharmacyAssignmentRepository assignments,
                                             G1PharmacistDirectory g1) {
        this.applications = applications;
        this.objectMapper = objectMapper;
        this.pharmacies = pharmacies;
        this.assignments = assignments;
        this.g1 = g1;
    }

    @Transactional
    public Acceptance receive(PharmacyIntegrationRequest request) {
        JsonNode requestPayload = objectMapper.valueToTree(request);
        String payloadJson = writeJson(requestPayload);
        String externalRequestId = request.externalRequestId().toString();

        var application = applications.insertIfAbsent(UUID.randomUUID(), externalRequestId, payloadJson)
                .orElseGet(() -> applications.findByExternalRequestId(externalRequestId)
                        .orElseThrow(() -> new IllegalStateException("Idempotent application insert disappeared")));

        if (!readJson(application.formPayload()).equals(requestPayload)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Idempotency-Key already belongs to a different pharmacy application.");
        }

        return new Acceptance(application.id().toString(), "PENDING_REVIEW");
    }

    @Transactional(readOnly = true)
    public PageResult list(String requestedStatus, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La page doit être positive et la taille comprise entre 1 et 100.");
        }
        String status = normalizeStatus(requestedStatus);
        long offset = (long) page * size;
        return new PageResult(applications.list(status, size, offset), page, size, applications.count(status));
    }

    @Transactional(readOnly = true)
    public ApplicationDetail get(UUID id) {
        return detail(find(id));
    }

    @Transactional
    public ApplicationDetail startReview(UUID id) {
        Application application = lock(id);
        if ("RECEIVED".equals(application.status())) {
            applications.moveToReview(id);
            application = find(id);
        } else if (!"UNDER_REVIEW".equals(application.status())) {
            throw invalidTransition(application.status(), "UNDER_REVIEW");
        }
        return detail(application);
    }

    /**
     * Approval is the only point where this request provisions an INS pharmacist and a PRIVATE
     * office. The stable office code and row lock make a repeated approval idempotent.
     */
    @Transactional
    public ApplicationDetail approve(UUID id, String reviewerUid, String note) {
        Application application = lock(id);
        if ("APPROVED".equals(application.status())) return detail(application);
        if (!"UNDER_REVIEW".equals(application.status())) {
            throw invalidTransition(application.status(), "APPROVED");
        }
        String reviewNote = cleanNote(note);

        PharmacyIntegrationRequest form = readRequest(application.formPayload());
        var pharmacistRequest = form.responsiblePharmacist();
        String pharmacyCode = "PRV-" + application.id();
        var submittedPharmacy = form.pharmacy();
        PharmacyDto pharmacy = new PharmacyDto(pharmacyCode, submittedPharmacy.name(),
                submittedPharmacy.address(), submittedPharmacy.regionCode(), submittedPharmacy.provinceCode(),
                submittedPharmacy.communeCode(), submittedPharmacy.phone(), submittedPharmacy.latitude(),
                submittedPharmacy.longitude(), PharmacySector.PRIVATE);
        // Validate and stage local territory/office data before making a remote G1 call.
        PharmacyEntity created = pharmacies.createPrivate(pharmacy);
        var pharmacist = g1.findOrCreateForRegistration(new PublicPharmacyCreateRequest.Pharmacist(
                pharmacistRequest.nom(), pharmacistRequest.prenom(), pharmacistRequest.cin(),
                pharmacistRequest.email(), pharmacistRequest.telephone()));

        if (assignments.create(created.code(), pharmacist.uid(), pharmacist.inpe()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le pharmacien a déjà une affectation active. Vérifiez ses affectations avant l'approbation.");
        }
        if (!applications.finishReview(id, "APPROVED", reviewerUid, reviewNote, created.code())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La demande a déjà été traitée par un autre administrateur.");
        }
        return detail(find(id));
    }

    @Transactional
    public ApplicationDetail reject(UUID id, String reviewerUid, String note) {
        Application application = lock(id);
        if ("REJECTED".equals(application.status())) return detail(application);
        if (!"UNDER_REVIEW".equals(application.status())) {
            throw invalidTransition(application.status(), "REJECTED");
        }
        if (note == null || note.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Un motif est obligatoire pour refuser une demande.");
        }
        String reviewNote = cleanNote(note);
        if (!applications.finishReview(id, "REJECTED", reviewerUid, reviewNote, null)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La demande a déjà été traitée par un autre administrateur.");
        }
        return detail(find(id));
    }

    private Application find(UUID id) {
        return applications.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Demande d'intégration introuvable."));
    }

    private Application lock(UUID id) {
        return applications.lockById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Demande d'intégration introuvable."));
    }

    private ApplicationDetail detail(Application application) {
        return new ApplicationDetail(application.id().toString(), application.externalRequestId(),
                application.status(), application.submittedAt(), readJson(application.formPayload()),
                application.reviewedByUid(), application.reviewedAt(), application.reviewNote(),
                application.createdPharmacyCode());
    }

    private PharmacyIntegrationRequest readRequest(String value) {
        try {
            return objectMapper.treeToValue(readJson(value), PharmacyIntegrationRequest.class);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Stored pharmacy application does not match its contract", failure);
        }
    }

    private JsonNode readJson(String payload) {
        try {
            return objectMapper.readTree(payload);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Stored pharmacy application is invalid JSON", failure);
        }
    }

    private String writeJson(JsonNode payload) {
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Unable to serialize pharmacy application", failure);
        }
    }

    private String normalizeStatus(String status) {
        if (status == null || status.isBlank()) return null;
        String normalized = status.strip().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(normalized)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Statut de demande inconnu.");
        }
        return normalized;
    }

    private String cleanNote(String note) {
        if (note == null || note.isBlank()) return null;
        String cleaned = note.strip();
        if (cleaned.length() > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le commentaire est limité à 1000 caractères.");
        }
        return cleaned;
    }

    private ResponseStatusException invalidTransition(String current, String requested) {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "Transition de demande impossible : " + current + " vers " + requested + ".");
    }

    public record Acceptance(String requestId, String status) {}
    public record PageResult(List<Summary> items, int page, int size, long totalElements) {}
    public record ApplicationDetail(String requestId, String externalRequestId, String status,
                                    java.time.OffsetDateTime submittedAt, JsonNode formPayload,
                                    String reviewedByUid, java.time.OffsetDateTime reviewedAt,
                                    String reviewNote, String createdPharmacyCode) {}
}
