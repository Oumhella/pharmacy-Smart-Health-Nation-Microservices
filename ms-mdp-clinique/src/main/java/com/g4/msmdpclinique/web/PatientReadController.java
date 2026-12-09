package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.fhir.mapper.PatientMapper;
import com.g4.msmdpclinique.security.ReadPermissionFilter;
import com.g4.msmdpclinique.service.EverythingService;
import com.g4.msmdpclinique.service.PatientReadService;
import com.g4.msmdpclinique.web.dto.fhir.FhirBundle;
import com.g4.msmdpclinique.web.dto.fhir.FhirPatient;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** FHIR R4 Patient read endpoints. Access and read logging: {@link ReadPermissionFilter}. */
@RestController
public class PatientReadController {

    private final PatientReadService patientReadService;
    private final PatientMapper patientMapper;
    private final EverythingService everythingService;

    public PatientReadController(PatientReadService patientReadService,
                                 PatientMapper patientMapper,
                                 EverythingService everythingService) {
        this.patientReadService = patientReadService;
        this.patientMapper = patientMapper;
        this.everythingService = everythingService;
    }

    @GetMapping("/fhir/v1/mdp/Patient")
    public FhirBundle searchByIdentifier(@RequestParam("identifier") String ins, HttpServletRequest request) {
        if (ins == null || ins.isBlank()) {
            throw new BadRequestException("Le paramètre identifier est obligatoire.");
        }
        List<FhirPatient> matches = patientReadService.findByIns(ins.trim()).stream()
                .map(patient -> view(patient, request))
                .toList();
        return FhirBundle.searchset(matches);
    }

    @GetMapping("/fhir/v1/mdp/Patient/{patientId}")
    public FhirPatient getById(@PathVariable String patientId, HttpServletRequest request) {
        return view(patientReadService.getByIdOrIns(patientId), request);
    }

    @GetMapping("/fhir/v1/mdp/Patient/{patientId}/$everything")
    public FhirBundle everything(@PathVariable String patientId) {
        return everythingService.assemble(patientId);
    }

    /** The full Patient only for a role known to be entitled to it; otherwise the minimal one. */
    private FhirPatient view(Patient patient, HttpServletRequest request) {
        String role = ReadPermissionFilter.grantedRole(request);
        return role == null || "PHARMACIEN".equals(role)
                ? patientMapper.toFhirMinimal(patient)
                : patientMapper.toFhir(patient);
    }
}
