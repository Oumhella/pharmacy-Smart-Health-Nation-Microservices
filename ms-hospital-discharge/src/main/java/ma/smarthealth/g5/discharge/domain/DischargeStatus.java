package ma.smarthealth.g5.discharge.domain;

public enum DischargeStatus {
    PREPARING,
    WAITING_MEDICAL_VALIDATION,
    WAITING_DEPARTURE,
    WAITING_G4_SYNC,
    COMPLETED,
    CANCELLED
}
