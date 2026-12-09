package ma.smarthealth.g5.discharge.mapper;
import ma.smarthealth.g5.discharge.dto.response.DischargeEventResponse;
import ma.smarthealth.g5.discharge.domain.DischargeEvent;
import org.springframework.stereotype.Component;
import java.util.Objects;
@Component
public class DischargeEventMapper {
    public DischargeEventResponse toResponse(DischargeEvent event) {
        Objects.requireNonNull(event, "event");
        return new DischargeEventResponse(event.getId(), event.getEventType(), event.getActorId(),
                event.getDetails(), UtcDates.toInstant(event.getCreatedAt()));
    }
}
