package ma.smarthealth.g5.discharge.security;

public interface CurrentUserProvider {
    CurrentUserContext requireDoctor();
}
