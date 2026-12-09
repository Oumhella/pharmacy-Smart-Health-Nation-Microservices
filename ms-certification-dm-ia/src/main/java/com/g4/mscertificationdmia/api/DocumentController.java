package com.g4.mscertificationdmia.api;

import com.g4.mscertificationdmia.api.dto.DocumentResponse;
import com.g4.mscertificationdmia.domain.DocType;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.service.DocumentService;
import com.g4.mscertificationdmia.service.DocumentService.DocumentContent;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/certification")
public class DocumentController {

    private final DocumentService service;

    public DocumentController(DocumentService service) {
        this.service = service;
    }

    @PostMapping(path = "/dossiers/{id}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('CHERCHEUR')")
    public ResponseEntity<DocumentResponse> upload(@PathVariable UUID id,
                                                   @RequestParam("file") MultipartFile file,
                                                   @RequestParam("docType") DocType docType) {
        var doc = service.upload(id, docType, file, CurrentUser.current());
        return ResponseEntity.status(HttpStatus.CREATED).body(DocumentResponse.from(doc));
    }

    @GetMapping("/dossiers/{id}/documents")
    @PreAuthorize("hasAnyRole('CHERCHEUR','AGENT_AGENCE','MEMBRE_COMITE')")
    public List<DocumentResponse> list(@PathVariable UUID id) {
        return service.list(id, CurrentUser.current()).stream().map(DocumentResponse::from).toList();
    }

    @GetMapping("/dossiers/{id}/documents/{docId}/content")
    @PreAuthorize("hasAnyRole('CHERCHEUR','AGENT_AGENCE','MEMBRE_COMITE')")
    public ResponseEntity<InputStreamResource> download(@PathVariable UUID id, @PathVariable UUID docId) {
        DocumentContent content = service.download(id, docId, CurrentUser.current());
        var doc = content.document();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(doc.getContentType()))
                .contentLength(doc.getSizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(doc.getFileName(), StandardCharsets.UTF_8)
                                .build().toString())
                .body(new InputStreamResource(content.stream()));      // closed by Spring after writing
    }

    @DeleteMapping("/dossiers/{id}/documents/{docId}")
    @PreAuthorize("hasRole('CHERCHEUR')")
    public ResponseEntity<Void> delete(@PathVariable UUID id, @PathVariable UUID docId) {
        service.delete(id, docId, CurrentUser.current());
        return ResponseEntity.noContent().build();
    }
}
