package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.RiskClass;
import java.time.Instant;
import java.util.UUID;

public record RegistryItemResponse(UUID aiId, String name, String version, String organization,
                                   boolean publicSector, RiskClass riskClass, Instant registeredAt) { }
