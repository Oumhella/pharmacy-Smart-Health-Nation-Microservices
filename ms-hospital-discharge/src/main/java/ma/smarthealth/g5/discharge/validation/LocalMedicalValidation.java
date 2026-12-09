package ma.smarthealth.g5.discharge.validation;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Explicit capability gate: no actual G4 document publication is implemented. */
@Component
@Profile("local & !mysql & !prod & !production")
public class LocalMedicalValidation {}
