package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.fhir.mapper.AllergyIntoleranceMapper;
import com.g4.msmdpclinique.fhir.mapper.CompositionMapper;
import com.g4.msmdpclinique.fhir.mapper.ConditionMapper;
import com.g4.msmdpclinique.fhir.mapper.DiagnosticReportMapper;
import com.g4.msmdpclinique.fhir.mapper.DocumentReferenceMapper;
import com.g4.msmdpclinique.fhir.mapper.EncounterMapper;
import com.g4.msmdpclinique.fhir.mapper.MedicationDispenseMapper;
import com.g4.msmdpclinique.fhir.mapper.MedicationRequestMapper;
import com.g4.msmdpclinique.fhir.mapper.ObservationMapper;
import com.g4.msmdpclinique.fhir.mapper.OrganizationMapper;
import com.g4.msmdpclinique.fhir.mapper.PatientMapper;
import com.g4.msmdpclinique.fhir.mapper.ProcedureMapper;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.web.dto.fhir.FhirBundle;
import org.springframework.stereotype.Service;

import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Assembles the full FHIR {@code $everything} Bundle for a patient (conventions.md §2, topic-a-fhir-bundle.md). */
@Service
public class EverythingService {

    private final PatientReadService patientReadService;
    private final ConsultationRepository consultations;
    private final PatientMapper patientMapper;
    private final OrganizationMapper organizationMapper;
    private final ConditionMapper conditionMapper;
    private final AllergyIntoleranceMapper allergyMapper;
    private final EncounterMapper encounterMapper;
    private final ObservationMapper observationMapper;
    private final ProcedureMapper procedureMapper;
    private final MedicationRequestMapper medicationRequestMapper;
    private final MedicationDispenseMapper medicationDispenseMapper;
    private final DiagnosticReportMapper diagnosticReportMapper;
    private final CompositionMapper compositionMapper;
    private final DocumentReferenceMapper documentReferenceMapper;

    public EverythingService(PatientReadService patientReadService,
                             ConsultationRepository consultations,
                             PatientMapper patientMapper,
                             OrganizationMapper organizationMapper,
                             ConditionMapper conditionMapper,
                             AllergyIntoleranceMapper allergyMapper,
                             EncounterMapper encounterMapper,
                             ObservationMapper observationMapper,
                             ProcedureMapper procedureMapper,
                             MedicationRequestMapper medicationRequestMapper,
                             MedicationDispenseMapper medicationDispenseMapper,
                             DiagnosticReportMapper diagnosticReportMapper,
                             CompositionMapper compositionMapper,
                             DocumentReferenceMapper documentReferenceMapper) {
        this.patientReadService = patientReadService;
        this.consultations = consultations;
        this.patientMapper = patientMapper;
        this.organizationMapper = organizationMapper;
        this.conditionMapper = conditionMapper;
        this.allergyMapper = allergyMapper;
        this.encounterMapper = encounterMapper;
        this.observationMapper = observationMapper;
        this.procedureMapper = procedureMapper;
        this.medicationRequestMapper = medicationRequestMapper;
        this.medicationDispenseMapper = medicationDispenseMapper;
        this.diagnosticReportMapper = diagnosticReportMapper;
        this.compositionMapper = compositionMapper;
        this.documentReferenceMapper = documentReferenceMapper;
    }

    /** The {@code $everything} Bundle: the full Patient (CIN, contact, address included). */
    public FhirBundle assemble(String patientIdOrIns) {
        return assemble(patientIdOrIns, false);
    }

    /**
     * The Bundle sent to G3 on Topic A: identical to {@link #assemble(String)} except that its Patient is the
     * minimal one (INS, name, gender, birth date, {@code active}): no CIN, contact or address.
     */
    public FhirBundle assembleForResearch(String patientIdOrIns) {
        return assemble(patientIdOrIns, true);
    }

    private FhirBundle assemble(String patientIdOrIns, boolean minimalPatient) {
        Patient patient = patientReadService.getByIdOrIns(patientIdOrIns);
        List<Consultation> patientConsultations = consultations.findByPatientId(patient.id());

        List<Object> resources = new ArrayList<>();
        resources.add(minimalPatient ? patientMapper.toFhirMinimal(patient) : patientMapper.toFhir(patient));

        Map<String, Object> organizations = new LinkedHashMap<>();
        for (Consultation c : patientConsultations) {
            if (c.organization() != null && c.organization().id() != null) {
                organizations.putIfAbsent(c.organization().id(), organizationMapper.toFhir(c.organization()));
            }
            if (c.prescriptions() != null) {
                for (Consultation.Prescription p : c.prescriptions()) {
                    if (p.dispensations() != null) {
                        for (Consultation.Dispensation d : p.dispensations()) {
                            if (d.pharmacie() != null && d.pharmacie().id() != null) {
                                organizations.putIfAbsent(d.pharmacie().id(), organizationMapper.toFhir(d.pharmacie()));
                            }
                        }
                    }
                }
            }
        }
        resources.addAll(organizations.values());

        if (patient.conditions() != null) {
            patient.conditions().forEach(c -> resources.add(conditionMapper.toFhir(c, patient.id())));
        }
        if (patient.allergies() != null) {
            patient.allergies().forEach(a -> resources.add(allergyMapper.toFhir(a, patient.id())));
        }

        for (Consultation c : patientConsultations) {
            resources.add(encounterMapper.toFhir(c));

            if (c.diagnoses() != null) {
                for (int i = 0; i < c.diagnoses().size(); i++) {
                    resources.add(conditionMapper.toFhirDiagnosis(c.diagnoses().get(i), patient.id(), c.id(), i + 1));
                }
            }
            if (c.observations() != null) {
                c.observations().forEach(o -> resources.add(observationMapper.toFhir(o, patient.id(), c.id())));
            }
            if (c.procedures() != null) {
                c.procedures().forEach(p -> resources.add(procedureMapper.toFhir(p, patient.id(), c.id())));
            }
            if (c.prescriptions() != null) {
                String authoredOn = c.startDate() == null ? null
                        : DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(c.startDate().atOffset(ZoneOffset.UTC));
                String doctorInpe = c.doctor() == null ? null : c.doctor().inpe();
                for (Consultation.Prescription pres : c.prescriptions()) {
                    resources.add(medicationRequestMapper.toFhir(pres, patient.id(), c.id(), authoredOn, doctorInpe));
                    if (pres.dispensations() != null) {
                        pres.dispensations().forEach(d ->
                                resources.add(medicationDispenseMapper.toFhir(d, pres, patient.id())));
                    }
                }
            }
            diagnosticReportMapper.toFhir(c).ifPresent(resources::add);
            compositionMapper.toFhir(c).ifPresent(resources::add);
            if (c.attachedDocuments() != null) {
                c.attachedDocuments().forEach(d ->
                        resources.add(documentReferenceMapper.toFhir(d, patient.id(), c.id())));
            }
        }

        return FhirBundle.collection(resources);
    }
}
