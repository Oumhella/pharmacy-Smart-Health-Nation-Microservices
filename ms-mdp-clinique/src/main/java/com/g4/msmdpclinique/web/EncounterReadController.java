package com.g4.msmdpclinique.web;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.fhir.mapper.EncounterMapper;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.service.PatientReadService;
import com.g4.msmdpclinique.web.dto.fhir.FhirBundle;
import com.g4.msmdpclinique.web.dto.fhir.FhirEncounter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** FHIR R4 Encounter read endpoints. Access and read logging: {@code ReadPermissionFilter}. */
@RestController
public class EncounterReadController {

    private final PatientReadService patientReadService;
    private final ConsultationRepository consultations;
    private final EncounterMapper encounterMapper;

    public EncounterReadController(PatientReadService patientReadService,
                                   ConsultationRepository consultations,
                                   EncounterMapper encounterMapper) {
        this.patientReadService = patientReadService;
        this.consultations = consultations;
        this.encounterMapper = encounterMapper;
    }

    @GetMapping("/fhir/v1/mdp/Encounter")
    public FhirBundle search(
            @RequestParam(value = "patient", required = false) String patientIdOrIns,
            @RequestParam(value = "practitioner", required = false) String practitionerInpe) {
        boolean hasPatient = patientIdOrIns != null && !patientIdOrIns.isBlank();
        boolean hasPractitioner = practitionerInpe != null && !practitionerInpe.isBlank();
        if (!hasPatient && !hasPractitioner) {
            throw new BadRequestException("Le paramètre patient ou practitioner est obligatoire.");
        }
        List<Consultation> matched;
        if (hasPatient) {
            Patient patient = patientReadService.getByIdOrIns(patientIdOrIns.trim());
            matched = consultations.findByPatientId(patient.id()).stream()
                    .filter(c -> !hasPractitioner
                            || (c.doctor() != null && practitionerInpe.trim().equals(c.doctor().inpe())))
                    .toList();
        } else {
            matched = consultations.findByDoctorInpe(practitionerInpe.trim());
        }
        return FhirBundle.searchset(matched.stream().map(encounterMapper::toFhir).toList());
    }

    @GetMapping("/fhir/v1/mdp/Encounter/{encounterId}")
    public FhirEncounter getById(@PathVariable String encounterId) {
        Consultation consultation = consultations.findById(encounterId)
                .orElseThrow(() -> new NotFoundException("Consultation introuvable : " + encounterId));
        return encounterMapper.toFhir(consultation);
    }
}
