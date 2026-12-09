package ma.smarthealth.g5.discharge.exception;

import ma.smarthealth.g5.discharge.domain.DischargeStatus;

public class InvalidDischargeTransitionException extends IllegalArgumentException {
    public InvalidDischargeTransitionException(DischargeStatus current, DischargeStatus target) {
        super("Invalid discharge status transition from " + current + " to " + target);
    }
}
