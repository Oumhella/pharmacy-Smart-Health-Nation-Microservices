package ma.smarthealth.g5.discharge.dto.response;
import java.time.Instant;
/** Event details must contain no clinical content; access must be authorized. */
public record DischargeEventResponse(Long id, String eventType, String actorId, String details, Instant createdAt) {}

