package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.DossierDocument;

import java.time.Instant;
import java.util.UUID;

public record DocumentResponse(UUID id, String docType, String fileName, String contentType,
                               long sizeBytes, String sha256, Instant uploadedAt) {

    public static DocumentResponse from(DossierDocument d) {
        return new DocumentResponse(d.getId(), d.getDocType().name(), d.getFileName(), d.getContentType(),
                d.getSizeBytes(), d.getSha256(), d.getUploadedAt());
    }
}
