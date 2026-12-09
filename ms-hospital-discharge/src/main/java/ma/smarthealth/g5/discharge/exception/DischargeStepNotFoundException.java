package ma.smarthealth.g5.discharge.exception;
public class DischargeStepNotFoundException extends RuntimeException {
    public DischargeStepNotFoundException() { super("Discharge step not found."); }
}
