package ma.smarthealth.g5.discharge.mapper;
import java.time.*;
import java.time.temporal.ChronoUnit;
final class UtcDates {
    private UtcDates() {}
    static Instant toInstant(LocalDateTime value) {
        return value == null ? null : value.toInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS);
    }
    static Instant toInstant(Instant value) {
        return value == null ? null : value.truncatedTo(ChronoUnit.MILLIS);
    }
}
