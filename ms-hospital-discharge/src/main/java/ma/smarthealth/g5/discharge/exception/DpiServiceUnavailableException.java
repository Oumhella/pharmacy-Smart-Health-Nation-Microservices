package ma.smarthealth.g5.discharge.exception;
public class DpiServiceUnavailableException extends RuntimeException {
    public DpiServiceUnavailableException() { super("The DPI service is temporarily unavailable."); }
}
