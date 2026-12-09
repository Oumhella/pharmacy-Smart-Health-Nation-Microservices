package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.EvaluationMode;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CreateEvaluationRequest(@NotNull EvaluationMode mode, @NotNull UUID testSetId) {
}
