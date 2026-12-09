package com.g4.msaigrc.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ImpactAnalysisRequest(@NotBlank @Size(max = 20000) String content) { }
