package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.RequirementStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RequirementUpdateRequest(@NotNull RequirementStatus status, @Size(max = 4000) String comment) { }
