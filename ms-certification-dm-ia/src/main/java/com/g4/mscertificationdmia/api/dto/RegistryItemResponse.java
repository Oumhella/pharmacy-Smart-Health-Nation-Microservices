package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.RegistryEntry;

import java.time.Instant;
import java.time.LocalDate;

/** Public registry entry: minimal fields only (spec 7.2, open point 7). No documents, results or personal data. */
public record RegistryItemResponse(
        String aiId, String certificateNumber, String name, String version, String organization,
        String riskClass, String status, LocalDate certifiedAt, LocalDate nextRecertificationAt, Instant suspendedAt) {

    public static RegistryItemResponse from(RegistryEntry e) {
        return new RegistryItemResponse(e.getAiId(), e.getCertificateNumber(), e.getAiName(), e.getAiVersion(),
                e.getOrganization(), e.getRiskClass().name(), e.getStatus().name(), e.getCertifiedAt(),
                e.getNextRecertificationAt(), e.getSuspendedAt());
    }
}
