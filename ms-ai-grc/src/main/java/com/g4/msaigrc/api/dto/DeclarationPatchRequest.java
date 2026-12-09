package com.g4.msaigrc.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

public record DeclarationPatchRequest(
        @Size(max = 200) String name,
        @Size(max = 200) String version,
        @Size(max = 200) String organization,
        Boolean publicSector,
        String intendedUse,
        String trainingDataSource,
        @Valid RiskQuestionnaireRequest questionnaire) {
}
