package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.CertificationDossier;

import java.time.Instant;
import java.util.UUID;

public record DossierResponse(
        UUID id, String type, String status, String aiId, String aiVersion, String riskClass,
        String aiName, String organization, boolean publicSector, boolean certificationRequired,
        Instant openedAt, long version) {

    public static DossierResponse from(CertificationDossier d) {
        return new DossierResponse(d.getId(), d.getType().name(), d.getStatus().name(), d.getAiId(),
                d.getAiVersion(), d.getRiskClassSnapshot().name(), d.getAiNameSnapshot(),
                d.getOrganizationSnapshot(), d.isPublicSector(), d.isCertificationRequired(),
                d.getOpenedAt(), d.getVersion());
    }
}
