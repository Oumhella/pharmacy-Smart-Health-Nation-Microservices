package ma.smarthealth.g5.discharge.exception;
public class DischargeAlreadyExistsException extends RuntimeException {
    public DischargeAlreadyExistsException() { super("A discharge workflow already exists for this encounter."); }
}
