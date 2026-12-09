package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.RequirementCode;
import com.g4.msaigrc.domain.RequirementStatus;
import java.time.Instant;
import java.util.UUID;

public record RequirementResponse(UUID aiId, RequirementCode code, RequirementStatus status,
                                  String comment, String checkedByUid, Instant checkedAt) { }
