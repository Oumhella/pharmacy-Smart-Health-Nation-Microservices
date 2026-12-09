package ma.smarthealth.g5.discharge.client.g4.dto;
import java.time.LocalDate;
/** Internal provisional contract, not a confirmed G4 resource. */
public record G4PatientDto(String patientIns, String patientReference, String firstName,
        String lastName, LocalDate birthDate, String gender) {}

