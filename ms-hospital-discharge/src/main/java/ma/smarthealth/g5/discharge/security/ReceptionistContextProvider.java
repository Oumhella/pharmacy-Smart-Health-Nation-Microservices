package ma.smarthealth.g5.discharge.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

/** Resolves identity exclusively from an authenticated token, never from request headers. */
@Component
public class ReceptionistContextProvider {
    public ReceptionistContext resolve(HttpServletRequest request) {
        var identity = G1Identity.require("RECEPTIONNISTE");
        return new ReceptionistContext(identity.uid(), null, identity.roles(), identity.activeHospital(), identity.hospitals());
    }
}
