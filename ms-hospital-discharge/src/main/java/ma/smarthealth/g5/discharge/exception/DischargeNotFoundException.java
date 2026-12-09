package ma.smarthealth.g5.discharge.exception;
public class DischargeNotFoundException extends RuntimeException {
    public DischargeNotFoundException() { super("Discharge workflow not found."); }
}
