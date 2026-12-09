package com.g4.mscertificationdmia.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** aiVersion is accepted for contract compatibility but ignored: the version comes from S1. */
public record OpenDossierRequest(
        @NotBlank @Size(max = 64) String aiId,
        @Size(max = 64) String aiVersion) {
}
