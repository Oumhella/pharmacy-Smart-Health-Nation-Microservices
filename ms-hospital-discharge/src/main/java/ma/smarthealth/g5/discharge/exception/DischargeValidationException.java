package ma.smarthealth.g5.discharge.exception;
public class DischargeValidationException extends RuntimeException {
    public DischargeValidationException() { super("The discharge conditions are not met."); }
}
