package com.g4.mscertificationdmia.integration;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record S1AiSystem(
        String aiId,
        String name,
        String version,
        String organization,
        boolean publicSector,
        String riskClass,              // null in S1 until validated, never null once REGISTERED
        String status,
        boolean certificationRequired, // display only, never blocks anything
        String ownerUid) {

    public boolean isRegistered() {
        return "REGISTERED".equals(status);
    }
}
