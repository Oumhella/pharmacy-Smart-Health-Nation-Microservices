package com.g4.msaigrc.api.dto;

import com.g4.msaigrc.domain.PatientImpact;

public record RiskQuestionnaireRequest(
        Boolean influencesClinicalDecision,
        Boolean humanOversight,
        PatientImpact patientImpact) {
}
