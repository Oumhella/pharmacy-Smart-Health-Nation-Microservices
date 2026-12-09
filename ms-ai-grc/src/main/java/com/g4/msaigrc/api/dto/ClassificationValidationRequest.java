package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.RiskClass;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ClassificationValidationRequest(@NotNull RiskClass riskClass, @Size(max = 4000) String justification) { }
