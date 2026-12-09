package com.g4.msaigrc.service;

import java.util.UUID;

/** Local boundary for requesting and receiving a simulated CNDP opinion. */
public interface CndpOpinionPort {
    void requestOpinion(UUID aiId, UUID analysisId);
    void receiveOpinion(UUID aiId, UUID analysisId, String opinion);
}
