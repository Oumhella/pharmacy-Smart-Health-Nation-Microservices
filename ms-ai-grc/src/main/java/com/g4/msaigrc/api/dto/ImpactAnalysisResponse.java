package com.g4.msaigrc.api.dto;

import java.time.Instant;
import java.util.UUID;

public record ImpactAnalysisResponse(UUID analysisId, UUID aiId, String content, String cndpOpinion,
                                     Instant cndpOpinionAt, String createdByUid, Instant createdAt) { }
