package ma.smarthealth.g5.discharge.client.g4;
/** Reserved for malformed upstream responses in a future real adapter. */
public class G4InvalidResponseException extends RuntimeException {
    public G4InvalidResponseException() { super("G4 returned an invalid response."); }
}

