package com.g4.msaigrc.service;

import org.springframework.stereotype.Component;
import java.util.UUID;

/** No network calls: the simulated request is recorded by the analysis audit event. */
@Component
public class SimulatedCndpOpinionAdapter implements CndpOpinionPort {
    @Override public void requestOpinion(UUID aiId, UUID analysisId) { }
    @Override public void receiveOpinion(UUID aiId, UUID analysisId, String opinion) { }
}
