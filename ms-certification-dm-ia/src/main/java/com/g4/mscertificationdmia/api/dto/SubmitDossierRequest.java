package com.g4.mscertificationdmia.api.dto;

import jakarta.validation.constraints.Size;

public record SubmitDossierRequest(
        @Size(max = 4000) String message) {
}
