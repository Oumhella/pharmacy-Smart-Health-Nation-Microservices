package ma.smarthealth.g5.discharge.security;

import org.springframework.stereotype.Component;

/** Reads only the validated G1 token; missing or inconsistent claims fail closed. */
@Component
public class JwtCurrentUserProvider implements CurrentUserProvider {
    @Override public CurrentUserContext requireDoctor() {
        var identity = G1Identity.require("MEDECIN");
        return new CurrentUserContext(identity.uid(), identity.inpe(), identity.activeHospital());
    }

}
