package com.g4.mscertificationdmia.api.dto;

import com.g4.mscertificationdmia.domain.DecisionOutcome;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Committee decision: CERTIFIED or REJECTED, justification mandatory (spec 5.3 rule 6). */
public record DecisionRequest(@NotNull DecisionOutcome outcome, @NotBlank @Size(max = 4000) String justification) {
}
