package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.AiSystemStatus;
import com.g4.msaigrc.domain.RiskClass;

import java.time.Instant;
import java.util.UUID;

public record ClassificationResponse(UUID aiId, AiSystemStatus status, RiskClass riskClass,
                                     RiskClass autoClass, boolean validated, boolean overridden,
                                     String justification, String validatedByUid, Instant validatedAt) { }
