package ma.smarthealth.g5.discharge.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import ma.smarthealth.g5.discharge.client.G4DpiClient;
import ma.smarthealth.g5.discharge.dto.CreateEncounterRequest;
import ma.smarthealth.g5.discharge.dto.EncounterSummaryDto;
import ma.smarthealth.g5.discharge.dto.PatientSummaryDto;
import ma.smarthealth.g5.discharge.exception.ApiException;
import ma.smarthealth.g5.discharge.security.ReceptionistContext;
import ma.smarthealth.g5.discharge.security.ReceptionistContextProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/reception")
public class ReceptionController {

    private final G4DpiClient g4DpiClient;
    private final ReceptionistContextProvider contextProvider;

    public ReceptionController(G4DpiClient g4DpiClient, ReceptionistContextProvider contextProvider) {
        this.g4DpiClient = g4DpiClient;
        this.contextProvider = contextProvider;
    }

    @GetMapping("/patients/{ins}")
    public PatientSummaryDto findPatient(@PathVariable String ins, HttpServletRequest request) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        // Until G1/G4 provide a patient-access policy, fail closed when no stay is tied to the active hospital.
        boolean assigned = g4DpiClient.findEncountersByPatientIns(ins).stream()
            .anyMatch(e -> ins.equalsIgnoreCase(e.patientIns()) && ctx.canAccessHospital(e.hospitalId()));
        if (!assigned) throw new ApiException(HttpStatus.FORBIDDEN, "PATIENT_ACCESS_UNCONFIRMED", "Accès patient non confirmé pour cet établissement.");
        return g4DpiClient.findPatientByIns(ins)
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PATIENT_NOT_FOUND", "Aucun patient trouvé pour l'INS " + ins));
    }

    @GetMapping("/patients/{ins}/encounters")
    public List<EncounterSummaryDto> listPatientEncounters(@PathVariable String ins, HttpServletRequest request) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        return g4DpiClient.findEncountersByPatientIns(ins).stream()
            .filter(e -> ins.equalsIgnoreCase(e.patientIns()) && ctx.canAccessHospital(e.hospitalId()))
            .toList();
    }

    @PostMapping("/encounters")
    @ResponseStatus(HttpStatus.CREATED)
    public EncounterSummaryDto createEncounter(
        @Valid @RequestBody CreateEncounterRequest body,
        HttpServletRequest request
    ) {
        ReceptionistContext ctx = contextProvider.resolve(request);
        return g4DpiClient.createEncounter(body, ctx.activeHospitalId());
    }
}
