package ma.smarthealth.g5.discharge.dto;

import java.time.Instant;
import java.util.List;

public record EncounterSummaryDto(
    String encounterId,
    String patientIns,
    String encounterClass,
    String status,
    String motif,
    Instant startDate,
    Instant endDate,
    String doctorInpe,
    String doctorName,
    String hospitalId,
    String hospitalName,
    List<String> procedureLabels,
    String dataSource
) {}
