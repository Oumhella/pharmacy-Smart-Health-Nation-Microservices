package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.AiSystemStatus;
import com.g4.msaigrc.domain.RiskClass;
import java.util.UUID;

/** Stable S2 read contract. Automatic classification is never included. */
public record AiSystemLookupResponse(UUID aiId, String name, String version, String organization,
                                     boolean publicSector, RiskClass riskClass, AiSystemStatus status,
                                     boolean certificationRequired, String ownerUid) { }
