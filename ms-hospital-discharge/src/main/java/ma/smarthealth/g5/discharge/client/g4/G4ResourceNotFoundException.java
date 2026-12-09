package ma.smarthealth.g5.discharge.client.g4;
/** Distinguishes external resources without exposing input identifiers. */
public class G4ResourceNotFoundException extends RuntimeException {
    public enum Resource { PATIENT, ENCOUNTER, DOCUMENT }
    private final Resource resource;
    public G4ResourceNotFoundException(Resource resource) {
        super("G4 resource not found: " + resource);
        this.resource = resource;
    }
    public Resource getResource() { return resource; }
}

