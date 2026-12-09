package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.Decision;
import com.g4.mscertificationdmia.domain.RegistryEntry;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** decidedBy is shown to staff only. Registry fields are present when the decision touched the registry. */
public record DecisionResponse(
        UUID id, String kind, String outcome, int versionNo, String justification, Instant decidedAt,
        String decidedBy, UUID registryEntryId, String certificateNumber, String registryStatus,
        LocalDate nextRecertificationAt) {

    public static DecisionResponse of(Decision d, RegistryEntry entry, boolean staff) {
        return new DecisionResponse(d.getId(), d.getKind().name(), d.getOutcome().name(), d.getVersionNo(),
                d.getJustification(), d.getDecidedAt(), staff ? d.getDecidedByUid() : null, d.getRegistryEntryId(),
                entry == null ? null : entry.getCertificateNumber(),
                entry == null ? null : entry.getStatus().name(),
                entry == null ? null : entry.getNextRecertificationAt());
    }

    public static DecisionResponse of(Decision d, boolean staff) {
        return of(d, null, staff);
    }
}
