package com.g4.mscertificationdmia.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RequestComplementRequest(
        @NotBlank @Size(max = 4000) String message) {
}
