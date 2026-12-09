package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.fhir.mapper.DocumentReferenceMapper;
import com.g4.msmdpclinique.service.AuthenticatedUser;
import com.g4.msmdpclinique.service.FileWriteService;
import com.g4.msmdpclinique.web.dto.FileUploadResponse;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;

/** Uploads the bytes of an attachment (conventions.md §7); reads are in {@link FileReadController}. */
@RestController
public class FileWriteController {

    private final FileWriteService files;

    public FileWriteController(FileWriteService files) {
        this.files = files;
    }

    @PostMapping(value = "/fhir/v1/mdp/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Envoyer un fichier à rattacher à une consultation",
            description = "Rôle MEDECIN, uniquement le médecin associé à la consultation, qui ne doit pas être "
                    + "cancelled. Parties : file (pdf, dicom, jpeg ou png), patient (id ou INS), encounter (id de la "
                    + "consultation). S4 choisit la clé (patient-{id}/consult-{id}/{nom}) ; un fichier de même nom "
                    + "n'est jamais écrasé (409). Le fichier ne fait partie du dossier qu'une fois référencé par "
                    + "POST DocumentReference.")
    public ResponseEntity<FileUploadResponse> upload(@RequestParam("file") MultipartFile file,
                                                     @RequestParam("patient") String patient,
                                                     @RequestParam("encounter") String encounter,
                                                     @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        String key = files.upload(file, patient, encounter, AuthenticatedUser.from(jwt, request.getRemoteAddr()));
        String url = DocumentReferenceMapper.FILES_URL + key;
        return ResponseEntity.created(URI.create(url)).body(new FileUploadResponse(key, url));
    }
}
