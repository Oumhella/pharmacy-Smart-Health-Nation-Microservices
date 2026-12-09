package ma.smarthealth.g5.discharge.dto.response;
import ma.smarthealth.g5.discharge.domain.DischargeStatus;
import java.time.Instant;
public record MedicalValidationResponse(Long dischargeId, String encounterId, DischargeStatus status, Instant medicalValidatedAt) {}

