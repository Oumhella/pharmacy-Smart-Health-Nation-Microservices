package ma.smarthealth.g5.discharge.dto.response;
import ma.smarthealth.g5.discharge.domain.DischargeStatus;
import java.time.Instant;
public record DischargeResponse(Long id, String patientIns, String encounterId, String doctorInpe,
        String hospitalId, DischargeStatus status, Instant medicalValidatedAt, Instant createdAt, Instant updatedAt) {}

