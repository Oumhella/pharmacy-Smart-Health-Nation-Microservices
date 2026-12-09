package ma.smarthealth.g5.discharge.security;

import java.util.List;

public record ReceptionistContext(
    String uid,
    String email,
    List<String> roles,
    String activeHospitalId,
    List<String> authorizedHospitals
) {
    public boolean isReceptionist() {
        return roles != null && roles.contains("RECEPTIONNISTE");
    }

    public boolean canAccessHospital(String hospitalId) {
        if (hospitalId == null || activeHospitalId == null) {
            return false;
        }
        return hospitalId.equals(activeHospitalId)
            && authorizedHospitals != null && authorizedHospitals.contains(hospitalId);
    }
}
