package ma.smarthealth.g5.discharge.client.g4.dto;
import java.time.Instant;
/** Mock metadata, not a claim about FHIR DocumentReference. */
public record G4DocumentReferenceDto(String documentId, String encounterId, String documentType,
        String status, Instant createdAt) {}

