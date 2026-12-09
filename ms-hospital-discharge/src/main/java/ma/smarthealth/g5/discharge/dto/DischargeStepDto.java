package ma.smarthealth.g5.discharge.dto;

import ma.smarthealth.g5.discharge.domain.DischargeStepStatus;
import ma.smarthealth.g5.discharge.domain.DischargeStepType;

import java.time.Instant;

public record DischargeStepDto(
    Long id,
    DischargeStepType stepType,
    DischargeStepStatus status,
    Instant completedAt,
    String completedBy
) {}
