package com.g4.msmdpclinique;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.integration.minio.MinioStorageService;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.repository.PatientRepository;
import com.g4.msmdpclinique.service.AuditEventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Who may read what, of which patient, and what the journal keeps of it. */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class ReadPermissionIntegrationTest extends AbstractMongoIntegrationTest {

    private static final String BASE = "/fhir/v1/mdp/";
    private static final String DOCTOR = "INPE000000042";
    private static final String OTHER_DOCTOR = "INPE000000099";
    private static final String SALMA_FILE = "patient-001/consult-001/bilan.pdf";
    private static final String OMAR_FILE = "patient-002/consult-002/scan.pdf";
    private static final List<String> CLINICAL = List.of("Observation", "Condition", "AllergyIntolerance",
            "MedicationRequest", "MedicationDispense", "DiagnosticReport", "DocumentReference", "Composition");

    @Autowired MockMvc mvc;
    @Autowired MongoOperations mongo;
    @Autowired PatientRepository patients;
    @Autowired ConsultationRepository consultations;
    @Autowired AuditEventRepository audits;

    @MockitoBean MinioStorageService minio;
    @MockitoSpyBean AuditEventService journal;

    @BeforeEach
    void reset() {
        patients.deleteAll();
        consultations.deleteAll();
        audits.deleteAll();
        mongo.remove(new Query(), "counters");
        patients.insert(patient("pat-001", "INS-0000000001"));
        patients.insert(patient("pat-002", "INS-0000000002"));
        // The doctor treats pat-001. For pat-002 they only ever had a cancelled consultation.
        consultations.insert(consultation("cons-001", "pat-001", "finished", DOCTOR, SALMA_FILE));
        consultations.insert(consultation("cons-002", "pat-002", "finished", OTHER_DOCTOR, OMAR_FILE));
        consultations.insert(consultation("cons-003", "pat-002", "cancelled", DOCTOR, null));
        consultations.insert(consultation("cons-004", "pat-002", "arrived", null, null));
        when(minio.open(anyString())).thenAnswer(call -> new MinioStorageService.StoredFile(
                new ByteArrayInputStream("PDF".getBytes(StandardCharsets.UTF_8)), "application/pdf"));
    }

    // ---------------- Doctor ----------------

    @Test
    void aDoctorReadsOnlyPatientsTheyHaveSeen() throws Exception {
        JwtRequestPostProcessor doctor = doctor(DOCTOR);
        for (String resource : CLINICAL) {
            read(resource + "?patient=pat-001", doctor).andExpect(status().isOk());
            read(resource + "?patient=pat-002", doctor).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            read(resource + "?patient=INS-0000000002", doctor).andExpect(status().isForbidden());
        }
        read("Patient/pat-001", doctor).andExpect(status().isOk()).andExpect(jsonPath("$.telecom").exists());
        read("Patient/pat-001/$everything", doctor).andExpect(status().isOk());
        read("Patient?identifier=INS-0000000001", doctor).andExpect(status().isOk());
        read("Encounter?patient=pat-001", doctor).andExpect(status().isOk());
        read("Encounter/cons-001", doctor).andExpect(status().isOk());
        for (String path : List.of("Patient/pat-002", "Patient/pat-002/$everything",
                "Patient?identifier=INS-0000000002", "Encounter?patient=pat-002", "Encounter/cons-002")) {
            read(path, doctor).andExpect(status().isForbidden());
        }
    }

    @Test
    void anUnknownTargetIsStillA404ForADoctor() throws Exception {
        read("Patient/pat-999", doctor(DOCTOR)).andExpect(status().isNotFound());
        read("Observation?patient=pat-999", doctor(DOCTOR)).andExpect(status().isNotFound());
        read("Encounter/cons-999", doctor(DOCTOR)).andExpect(status().isNotFound());
        read("Observation", doctor(DOCTOR)).andExpect(status().isBadRequest());
        assertThat(audits.findAll()).isEmpty();
    }

    @Test
    void aDoctorListsOnlyTheirOwnPractice() throws Exception {
        read("Encounter?practitioner=" + DOCTOR, doctor(DOCTOR)).andExpect(status().isOk());
        read("Encounter?practitioner=" + OTHER_DOCTOR, doctor(DOCTOR)).andExpect(status().isForbidden());
    }

    @Test
    void aDoctorWithoutInpeReadsNoDossierAndWritesNoAllergy() throws Exception {
        JwtRequestPostProcessor noInpe = user("9", "MEDECIN");
        // pat-002 has a consultation with no doctor: a null inpe must not match it.
        read("Patient/pat-002", noInpe).andExpect(status().isForbidden());
        read("Patient/pat-001/$everything", noInpe).andExpect(status().isForbidden());
        mvc.perform(post(BASE + "AllergyIntolerance").with(noInpe).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"resourceType":"AllergyIntolerance","clinicalStatus":{"coding":[{"code":"active"}]},
                                 "type":"allergy","criticality":"low","code":{"text":"Latex"},
                                 "patient":{"reference":"Patient/pat-002"}}
                                """))
                .andExpect(status().isForbidden());
        assertThat(patients.findById("pat-002").orElseThrow().allergies()).hasSize(1);
    }

    // ---------------- Patient ----------------

    @Test
    void aPatientReadsTheirOwnDossierAndNothingElse() throws Exception {
        JwtRequestPostProcessor salma = patientToken("INS-0000000001");
        for (String own : List.of("pat-001", "INS-0000000001")) {
            read("Patient/" + own + "/$everything", salma).andExpect(status().isOk());
            read("Patient/" + own, salma).andExpect(status().isOk()).andExpect(jsonPath("$.telecom").exists());
            read("Encounter?patient=" + own, salma).andExpect(status().isOk());
            for (String resource : CLINICAL) {
                read(resource + "?patient=" + own, salma).andExpect(status().isOk());
            }
        }
        read("Encounter/cons-001", salma).andExpect(status().isOk());
        // Another dossier, a reference that exists nowhere, a doctor's list and the journal.
        for (String path : List.of("Patient/pat-002/$everything", "Patient/pat-002", "Patient/pat-999",
                "Patient?identifier=INS-0000000002", "Observation?patient=pat-002", "Encounter?patient=pat-002",
                "Encounter/cons-002", "Encounter/cons-999", "Encounter?practitioner=" + DOCTOR,
                "AuditEvent?agent=9&date=ge2026-01-01&date=le2099-12-31")) {
            read(path, salma).andExpect(status().isForbidden());
        }
    }

    @Test
    void repeatingTheParameterDoesNotWidenAccess() throws Exception {
        JwtRequestPostProcessor salma = patientToken("INS-0000000001");
        read("Observation?patient=pat-001&patient=pat-002", salma).andExpect(status().isForbidden());
        read("Observation?patient=pat-002&patient=pat-001", salma).andExpect(status().isForbidden());
    }

    @Test
    void aPatientTokenWithoutInsOpensNothing() throws Exception {
        read("Patient/pat-001/$everything", user("3", "PATIENT")).andExpect(status().isForbidden());
    }

    // ---------------- Pharmacist ----------------

    @Test
    void aPharmacistReadsActivePrescriptionsAllergiesAndAMinimalPatient() throws Exception {
        JwtRequestPostProcessor pharmacist = user("5", "PHARMACIEN");
        read("MedicationRequest?patient=INS-0000000002&status=active", pharmacist)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.entry[0].resource.status").value("active"));
        for (String widened : List.of("", "&status=completed", "&status=active&status=completed", "&status=")) {
            read("MedicationRequest?patient=pat-002" + widened, pharmacist)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value(
                            "Un pharmacien ne lit que les prescriptions actives (status=active)."));
        }
        read("AllergyIntolerance?patient=pat-002", pharmacist).andExpect(status().isOk());

        for (String path : List.of("Patient/pat-001", "Patient?identifier=INS-0000000001")) {
            String root = path.contains("?") ? "$.entry[0].resource" : "$";
            read(path, pharmacist)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(root + ".identifier.length()").value(1))
                    .andExpect(jsonPath(root + ".identifier[0].value").value("INS-0000000001"))
                    .andExpect(jsonPath(root + ".name[0].family").value("Alaoui"))
                    .andExpect(jsonPath(root + ".birthDate").value("1990-05-14"))
                    .andExpect(jsonPath(root + ".telecom").doesNotExist())
                    .andExpect(jsonPath(root + ".address").doesNotExist());
        }
        for (String path : List.of("Patient/pat-001/$everything", "Encounter?patient=pat-001", "Encounter/cons-001",
                "Observation?patient=pat-001", "Condition?patient=pat-001", "Composition?patient=pat-001",
                "MedicationDispense?patient=pat-001", "DiagnosticReport?patient=pat-001",
                "DocumentReference?patient=pat-001", "files/" + SALMA_FILE)) {
            read(path, pharmacist).andExpect(status().isForbidden());
        }
    }

    @Test
    void severalRolesGiveTheUnionAndTheWidestViewThatApplies() throws Exception {
        JwtRequestPostProcessor both = jwt().jwt(token -> token.claim("uid", "9")
                .claim("roles", List.of("PHARMACIEN", "MEDECIN")).claim("inpe", DOCTOR));
        // Treating doctor of pat-001: full view. Not of pat-002: only what a pharmacist sees.
        read("Patient/pat-001", both).andExpect(status().isOk()).andExpect(jsonPath("$.telecom").exists());
        read("Patient/pat-002", both).andExpect(status().isOk()).andExpect(jsonPath("$.telecom").doesNotExist());
        read("Observation?patient=pat-002", both).andExpect(status().isForbidden());

        assertThat(audits.findAll()).extracting(event -> event.agent().role(), AuditEvent::reason)
                .containsExactly(tuple("MEDECIN", "patient_read"), tuple("PHARMACIEN", "pharmacy_read"),
                        tuple("PHARMACIEN", "permission_denied"));
    }

    // ---------------- Reception, journal, machines ----------------

    @Test
    void receptionReadsPatientsAndEncounterMetadataOnly() throws Exception {
        JwtRequestPostProcessor reception = user("42", "RECEPTIONNISTE");
        read("Patient?identifier=INS-0000000002", reception).andExpect(status().isOk());
        read("Patient/pat-002", reception).andExpect(status().isOk());
        read("Encounter?patient=pat-002", reception).andExpect(status().isOk());
        read("Encounter/cons-002", reception).andExpect(status().isOk());
        read("Patient/pat-002/$everything", reception).andExpect(status().isForbidden());
        for (String resource : CLINICAL) {
            read(resource + "?patient=pat-002", reception).andExpect(status().isForbidden());
        }
    }

    @Test
    void theJournalIsReadByTheCertAnalystAndByS3Only() throws Exception {
        String search = "AuditEvent?agent=9&date=ge2026-01-01&date=le2099-12-31";
        read(search, user("1", "ANALYSTE_CERT")).andExpect(status().isOk());
        read(search, service("ms-macert-soc")).andExpect(status().isOk());

        for (JwtRequestPostProcessor other : List.of(doctor(DOCTOR), user("42", "RECEPTIONNISTE"),
                user("5", "PHARMACIEN"), service("ms-health-data-exchange"),
                // A user who merely has that name as token subject.
                jwt().jwt(token -> token.subject("ms-macert-soc").claim("uid", "8")))) {
            read(search, other).andExpect(status().isForbidden());
        }
    }

    @Test
    void s3AndTheAnalystReadNothingButTheJournal() throws Exception {
        for (JwtRequestPostProcessor caller : List.of(service("ms-macert-soc"), user("1", "ANALYSTE_CERT"))) {
            for (String path : List.of("Patient/pat-001", "Patient?identifier=INS-0000000001",
                    "Patient/pat-001/$everything", "Encounter?patient=pat-001", "Encounter/cons-001",
                    "Observation?patient=pat-001", "AllergyIntolerance?patient=pat-001",
                    "MedicationRequest?patient=pat-001&status=active", "files/" + SALMA_FILE)) {
                read(path, caller).andExpect(status().isForbidden());
            }
        }
        verify(minio, never()).open(anyString());
    }

    @Test
    void theJournalIsSearchedByAccountAndTimeWindow() throws Exception {
        for (String incomplete : List.of("AuditEvent", "AuditEvent?agent=9",
                "AuditEvent?date=ge2026-01-01&date=le2099-12-31", "AuditEvent?agent=9&date=ge2026-01-01")) {
            read(incomplete, service("ms-macert-soc")).andExpect(status().isBadRequest());
        }
        assertThat(audits.findAll()).isEmpty();
    }

    @Test
    void aMachineOrRolelessTokenReadsNoDossier() throws Exception {
        for (JwtRequestPostProcessor caller : List.of(service("ms-health-data-exchange"),
                jwt().jwt(token -> token.claim("uid", "12")))) {
            read("Patient/pat-001", caller).andExpect(status().isForbidden());
            read("Observation?patient=pat-001", caller).andExpect(status().isForbidden());
            read("Observation", caller).andExpect(status().isForbidden());
        }
    }

    // ---------------- Files ----------------

    @Test
    void aFileIsReadOnlyByThoseWithAccessToItsPatient() throws Exception {
        read("files/" + SALMA_FILE, doctor(DOCTOR)).andExpect(status().isOk());
        read("files/" + SALMA_FILE, patientToken("INS-0000000001")).andExpect(status().isOk());
        read("files/" + OMAR_FILE, doctor(DOCTOR)).andExpect(status().isForbidden());
        read("files/" + OMAR_FILE, patientToken("INS-0000000001")).andExpect(status().isForbidden());
        read("files/" + SALMA_FILE, user("42", "RECEPTIONNISTE")).andExpect(status().isForbidden());
        // In the bucket perhaps, but referenced by no consultation: nobody's.
        read("files/patient-001/consult-001/orphan.pdf", doctor(DOCTOR)).andExpect(status().isForbidden());
        verify(minio, never()).open(OMAR_FILE);
        verify(minio, never()).open("patient-001/consult-001/orphan.pdf");

        assertThat(audits.findAll()).filteredOn(event -> "file_download".equals(event.reason()))
                .extracting(event -> event.agent().role(), event -> event.entity().patientId())
                .containsExactly(tuple("MEDECIN", "pat-001"), tuple("PATIENT", "pat-001"));
        assertThat(audits.findAll()).filteredOn(event -> "4".equals(event.outcome())).hasSize(4)
                .allSatisfy(event -> assertThat(event.scope()).isEqualTo("files.read"));
    }

    // ---------------- No way around ----------------

    @Test
    void headEncodedAndUnlistedPathsDoNotBypassTheMatrix() throws Exception {
        mvc.perform(head(BASE + "Patient/pat-002").with(doctor(DOCTOR))).andExpect(status().isForbidden());
        mvc.perform(get(URI.create(BASE + "%50atient/pat-002")).with(doctor(DOCTOR)))
                .andExpect(status().isForbidden());
        mvc.perform(get(URI.create(BASE + "Patient/pat-002/%24everything")).with(doctor(DOCTOR)))
                .andExpect(status().isForbidden());
        // A read route nobody has written a rule for is closed.
        read("Practitioner", doctor(DOCTOR)).andExpect(status().isForbidden());
        read("Patient/pat-001/_history", doctor(DOCTOR)).andExpect(status().isForbidden());
        mvc.perform(get(BASE + "Patient/pat-001")).andExpect(status().isUnauthorized());
    }

    // ---------------- Journal ----------------

    @Test
    void dossierAccessesAreLoggedOnceAndSubResourceReadsAreNot() throws Exception {
        JwtRequestPostProcessor doctor = jwt().jwt(token -> token.claim("uid", "9")
                .claim("roles", List.of("MEDECIN")).claim("inpe", DOCTOR).claim("etablissement_actif", "CHU-RAB-01"));
        read("Patient/pat-001", doctor);
        read("Patient?identifier=INS-0000000001", doctor);
        read("Patient/pat-001/$everything", doctor);
        read("Encounter?patient=pat-001", doctor);
        read("Encounter/cons-001", doctor);
        for (String resource : CLINICAL) {
            read(resource + "?patient=pat-001", doctor);
        }

        assertThat(audits.findAll())
                .extracting(AuditEvent::action, AuditEvent::outcome, AuditEvent::scope, AuditEvent::reason)
                .containsExactly(
                        tuple("R", "0", "patient.read", "patient_read"),
                        tuple("R", "0", "patient.read", "patient_search"),
                        tuple("R", "0", "patient.read", "everything_read"),
                        tuple("R", "0", "encounter.read", "encounter_list_read"));
        assertThat(audits.findAll()).allSatisfy(event -> {
            assertThat(event.agent()).isEqualTo(new AuditEvent.Agent("human", "9", DOCTOR, "MEDECIN", "127.0.0.1",
                    "CHU-RAB-01"));
            assertThat(event.entity()).isEqualTo(new AuditEvent.EntityRef("Patient", "pat-001", "pat-001"));
        });
    }

    @Test
    void privacyBoundaryReadsAreAllLogged() throws Exception {
        read("MedicationRequest?patient=pat-001&status=active", user("5", "PHARMACIEN"));
        read("AllergyIntolerance?patient=pat-001", user("5", "PHARMACIEN"));
        read("Observation?patient=pat-001", patientToken("INS-0000000001"));
        read("AuditEvent?agent=5&date=ge2026-01-01&date=le2099-12-31", service("ms-macert-soc"));

        assertThat(audits.findAll())
                .extracting(event -> event.agent().identity(), AuditEvent::scope, AuditEvent::reason,
                        AuditEvent::entity)
                .containsExactly(
                        tuple("5", "prescriptions.active", "pharmacy_read",
                                new AuditEvent.EntityRef("MedicationRequest", null, "pat-001")),
                        tuple("5", "allergies.read", "pharmacy_read",
                                new AuditEvent.EntityRef("AllergyIntolerance", null, "pat-001")),
                        tuple("3", "observation.read", "patient_self_read",
                                new AuditEvent.EntityRef("Observation", null, "pat-001")),
                        tuple("ms-macert-soc", "audit.read", "forensic_search",
                                new AuditEvent.EntityRef("Agent", "5", null)));
        assertThat(audits.findAll().get(3).agent().type()).isEqualTo("system");
    }

    @Test
    void aRefusedReadIsLoggedAgainstThePatientItAimedAt() throws Exception {
        read("Patient/INS-0000000002/$everything", doctor(DOCTOR)).andExpect(status().isForbidden());

        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.action()).isEqualTo("R");
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.reason()).isEqualTo("permission_denied");
            assertThat(event.agent().identity()).isEqualTo("9");
            assertThat(event.entity()).isEqualTo(new AuditEvent.EntityRef("Patient", "pat-002", "pat-002"));
        });
    }

    @Test
    void s3FindsAnAccountsAccessesByUidWithTheEstablishment() throws Exception {
        JwtRequestPostProcessor reception = jwt().jwt(token -> token.claim("uid", "1042")
                .claim("roles", List.of("RECEPTIONNISTE")).claim("etablissement_actif", "CHU-RAB-01"));
        read("Patient/pat-001", reception);

        read("AuditEvent?agent=1042&date=ge2026-01-01T00:00:00Z&date=le2099-12-31T23:59:59Z&_count=100",
                service("ms-macert-soc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.entry[0].resource.action").value("R"))
                .andExpect(jsonPath("$.entry[0].resource.agent[0].who.identifier.value").value("1042"))
                .andExpect(jsonPath("$.entry[0].resource.agent[0].network.address").value("127.0.0.1"))
                .andExpect(jsonPath("$.entry[0].resource.entity[0].what.reference").value("Patient/pat-001"))
                .andExpect(jsonPath("$.entry[0].resource.source.site").value("CHU-RAB-01"));
    }

    @Test
    void nothingIsReturnedWhenTheJournalCannotBeWritten() {
        doThrow(new IllegalStateException("journal down")).when(journal)
                .record(any(), any(), any(), any(), any(), any(), any());

        assertThatThrownBy(() -> read("Patient/pat-001/$everything", doctor(DOCTOR)))
                .hasMessage("journal down");
    }

    // ---------------- Helpers ----------------

    /** {@code path} is relative to the base and may carry a query string. */
    private ResultActions read(String path, JwtRequestPostProcessor caller) throws Exception {
        String[] parts = path.split("\\?", 2);
        var request = get(BASE + parts[0]).with(caller);
        if (parts.length == 2) {
            for (String pair : parts[1].split("&")) {
                Map.Entry<String, String> parameter = Map.entry(pair.substring(0, pair.indexOf('=')),
                        pair.substring(pair.indexOf('=') + 1));
                request.param(parameter.getKey(), parameter.getValue());
            }
        }
        return mvc.perform(request);
    }

    private static JwtRequestPostProcessor user(String uid, String role) {
        return jwt().jwt(token -> token.claim("uid", uid).claim("roles", List.of(role)));
    }

    private static JwtRequestPostProcessor doctor(String inpe) {
        return jwt().jwt(token -> token.claim("uid", "9").claim("roles", List.of("MEDECIN")).claim("inpe", inpe));
    }

    private static JwtRequestPostProcessor patientToken(String ins) {
        return jwt().jwt(token -> token.claim("uid", "3").claim("roles", List.of("PATIENT")).claim("ins", ins));
    }

    /** As G1 mints a {@code client_credentials} token: a subject, no user claims. */
    private static JwtRequestPostProcessor service(String clientId) {
        return jwt().jwt(token -> token.subject(clientId));
    }

    private static Patient patient(String id, String ins) {
        return new Patient(id, ins, "L" + id, true, "Alaoui", "Salma", "F", LocalDate.of(1990, 5, 14),
                "12 rue des Orangers", "Rabat", "+212600000000", "salma@example.ma", null,
                List.of(new Patient.Allergy("all-" + id.replace("-", "") + "-01", "Pénicilline", "allergy", "high",
                        "active", null, null, null)),
                List.of(), null);
    }

    private static Consultation consultation(String id, String patientId, String status, String inpe, String file) {
        List<Consultation.AttachedDocument> documents = file == null ? List.of() : List.of(
                new Consultation.AttachedDocument("doc-" + id.replace("-", "") + "-01", "lab_report", "pdf", file,
                        Instant.parse("2026-11-20T13:00:00Z"), "CHU-RAB-01", null));
        String suffix = id.substring(id.length() - 1);
        return new Consultation(id, patientId, status, "AMB", null, null, Instant.parse("2026-11-20T08:00:00Z"),
                null, inpe == null ? null : new Consultation.Doctor(inpe, "Benali", "Nadia", null),
                new Consultation.Organization("CHU-RAB-01", "CHU", "hospital"),
                List.of(), List.of(), List.of(),
                List.of(new Consultation.Prescription("pres-10" + suffix, "Amlodipine", null, "1/jour", null, null,
                        null, null, LocalDate.of(2026, 11, 20), null, "active", List.of())),
                null, documents);
    }
}
