package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.AiSystemStatus;
import com.g4.msaigrc.domain.RiskClass;

import java.time.Instant;
import java.util.UUID;

public record AgentQueueItemResponse(UUID aiId, String name, String organization, AiSystemStatus status,
                                     RiskClass autoClass, String assignedAgentUid, Instant submittedAt) { }
