package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.integration.minio.MinioStorageService;
import com.g4.msmdpclinique.security.PermissionMatrix;
import com.g4.msmdpclinique.security.ReadPermissionFilter;
import com.g4.msmdpclinique.service.AuditEventService;
import com.g4.msmdpclinique.service.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;

/** Streams attached binaries from MinIO (conventions.md §7). Ownership: {@code ReadPermissionFilter}. */
@RestController
public class FileReadController {

    private final MinioStorageService storage;
    private final AuditEventService audit;

    public FileReadController(MinioStorageService storage, AuditEventService audit) {
        this.storage = storage;
        this.audit = audit;
    }

    @GetMapping("/fhir/v1/mdp/files/{*storageKey}")
    public ResponseEntity<InputStreamResource> download(
            @PathVariable("storageKey") String rawKey,
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request) {
        String storageKey = rawKey != null && rawKey.startsWith("/") ? rawKey.substring(1) : rawKey;
        if (storageKey == null || storageKey.isBlank() || storageKey.contains("..")) {
            throw new BadRequestException("storage_key invalide.");
        }

        AuthenticatedUser caller = AuthenticatedUser.from(jwt, request.getRemoteAddr());
        String grantedRole = PermissionMatrix.grantingRole(PermissionMatrix.Operation.FILES_READ, caller.matrixRoles())
                .orElse(null);
        if (grantedRole == null) {
            audit.record(AuditEventService.ACTION_READ, AuditEventService.OUTCOME_REFUSED, caller, caller.firstRole(),
                    new AuditEvent.EntityRef("DocumentReference", storageKey, null), "files.read", "permission_denied");
            throw new ForbiddenException("Votre rôle ne permet pas d'accéder aux fichiers attachés.");
        }

        MinioStorageService.StoredFile file = storage.open(storageKey);
        audit.record(AuditEventService.ACTION_READ, AuditEventService.OUTCOME_SUCCESS, caller,
                Objects.requireNonNullElse(ReadPermissionFilter.grantedRole(request), grantedRole),
                new AuditEvent.EntityRef("DocumentReference", storageKey, ReadPermissionFilter.patientId(request)),
                "files.read", "file_download");

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .body(new InputStreamResource(file.stream()));
    }
}
