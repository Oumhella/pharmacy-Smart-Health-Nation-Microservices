package ma.smarthealth.g5.discharge.client.g4.dto;
import java.time.Instant;
/** Internal provisional contract; encounter status is independent of discharge status. */
public record G4EncounterDto(String encounterId, String patientIns, String hospitalId, String doctorInpe,
        String department, String encounterClass, String status, Instant admissionDate, Instant endDate) {}

