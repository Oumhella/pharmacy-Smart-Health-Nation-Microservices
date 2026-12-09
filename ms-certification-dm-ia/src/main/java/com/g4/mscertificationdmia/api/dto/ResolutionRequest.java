package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.SuspensionStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Committee resolution of a suspension case: CONFIRMED or MAINTAINED, justification mandatory. */
public record ResolutionRequest(@NotNull SuspensionStatus outcome, @NotBlank @Size(max = 4000) String justification) {
}
