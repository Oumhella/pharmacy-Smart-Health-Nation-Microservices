package com.g4.msmdpclinique;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.entity.Patient;
import com.g4.msmdpclinique.fhir.mapper.DocumentReferenceMapper;
import com.g4.msmdpclinique.integration.minio.MinioStorageService;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.repository.PatientRepository;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /files and POST DocumentReference against a real MongoDB, behind the real security chain, with MinIO
 * replaced by a mock. The patient has not consented to research, so nothing goes out on Topic A.
 */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
class AttachmentWriteIntegrationTest extends AbstractMongoIntegrationTest {

    private static final String FILES = "/fhir/v1/mdp/files";
    private static final String DOCUMENT_REFERENCE = "/fhir/v1/mdp/DocumentReference";
    private static final String DOCTOR = "INPE000000042";
    private static final String OTHER_DOCTOR = "INPE000000099";
    private static final String KEY = "patient-pat-001/consult-cons-002/bilan.pdf";
    private static final Instant START = Instant.parse("2026-12-05T09:00:00Z");

    @Autowired MockMvc mvc;
    @Autowired MongoOperations mongo;
    @Autowired ConsultationRepository consultations;
    @Autowired PatientRepository patients;
    @Autowired AuditEventRepository audits;
    @MockitoBean MinioStorageService minio;

    @BeforeEach
    void reset() {
        consultations.deleteAll();
        patients.deleteAll();
        audits.deleteAll();
        mongo.remove(new Query(), "counters");
        patients.insert(new Patient("pat-001", "INS-001", null, true, "Alaoui", "Salma", "female",
                LocalDate.of(1990, 5, 14), null, null, null, null, null, List.of(), List.of(),
                new Patient.ResearchConsent(false, START, "pat-001")));
        consultations.insert(consultation("cons-001", "arrived", null));
        consultations.insert(consultation("cons-002", "in-progress", DOCTOR));
        consultations.insert(consultation("cons-003", "cancelled", DOCTOR));
    }

    // --- POST /files ---------------------------------------------------------------------------------------

    @Test
    void theAssignedDoctorUploadsAFileUnderAKeyOfOurMakingAndItIsAudited() throws Exception {
        byte[] bytes = "PDF-BYTES".getBytes(StandardCharsets.UTF_8);

        // By INS, with a name that is not safe in a key.
        upload(doctor(DOCTOR), new MockMultipartFile("file", "Bilan Sanguin (1).pdf", "application/pdf", bytes),
                "INS-001", "cons-002")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.storage_key").value("patient-pat-001/consult-cons-002/Bilan_Sanguin__1_.pdf"))
                .andExpect(jsonPath("$.url").value(DocumentReferenceMapper.FILES_URL
                        + "patient-pat-001/consult-cons-002/Bilan_Sanguin__1_.pdf"))
                .andExpect(header().string("Location", DocumentReferenceMapper.FILES_URL
                        + "patient-pat-001/consult-cons-002/Bilan_Sanguin__1_.pdf"));

        verify(minio).store(eq("patient-pat-001/consult-cons-002/Bilan_Sanguin__1_.pdf"), any(InputStream.class),
                eq((long) bytes.length), eq("application/pdf"));
        // The bytes alone do not change the dossier.
        assertThat(stored("cons-002").attachedDocuments()).isEmpty();
        assertThat(audits.findAll()).singleElement().satisfies(event -> {
            assertThat(event.action()).isEqualTo("C");
            assertThat(event.outcome()).isEqualTo("0");
            assertThat(event.scope()).isEqualTo("files.write");
            assertThat(event.reason()).isEqualTo("file_uploaded");
            assertThat(event.agent().role()).isEqualTo("MEDECIN");
            assertThat(event.agent().inpe()).isEqualTo(DOCTOR);
            assertThat(event.entity()).isEqualTo(new AuditEvent.EntityRef("DocumentReference",
                    "patient-pat-001/consult-cons-002/Bilan_Sanguin__1_.pdf", "pat-001"));
        });
    }

    @Test
    void aClientCannotChooseTheFolderOfItsFile() throws Exception {
        upload(doctor(DOCTOR), pdf("../../patient-pat-002/consult-cons-009/x.pdf"), "pat-001", "cons-002")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.storage_key").value("patient-pat-001/consult-cons-002/x.pdf"));
    }

    @Test
    void anUploadIsRefusedAndAuditedWhenTheCallerOrTheConsultationDoesNotAllowIt() throws Exception {
        upload(doctor(OTHER_DOCTOR), pdf("a.pdf"), "pat-001", "cons-002").andExpect(status().isForbidden());
        upload(doctor(DOCTOR), pdf("a.pdf"), "pat-001", "cons-001").andExpect(status().isForbidden());
        upload(doctor(DOCTOR), pdf("a.pdf"), "pat-001", "cons-003").andExpect(status().isConflict());
        upload(doctor(DOCTOR), pdf("a.pdf"), "pat-001", "cons-404").andExpect(status().isNotFound());
        upload(doctor(DOCTOR), pdf("a.pdf"), "pat-404", "cons-002").andExpect(status().isNotFound());
        for (String role : List.of("RECEPTIONNISTE", "PHARMACIEN", "PATIENT", "ANALYSTE_CERT")) {
            upload(jwt().jwt(token -> token.claim("uid", "42").claim("roles", List.of(role))), pdf("a.pdf"),
                    "pat-001", "cons-002").andExpect(status().isForbidden());
        }
        mvc.perform(multipart(FILES).file(pdf("a.pdf")).param("patient", "pat-001").param("encounter", "cons-002"))
                .andExpect(status().isUnauthorized());

        verify(minio, never()).store(anyString(), any(), anyLong(), anyString());
        assertThat(audits.findAll()).hasSize(9).allSatisfy(event -> {
            assertThat(event.outcome()).isEqualTo("4");
            assertThat(event.scope()).isEqualTo("files.write");
        });
        assertThat(audits.findAll()).extracting(AuditEvent::reason).containsExactlyInAnyOrder("permission_denied",
                "permission_denied", "invalid_status_transition", "encounter_not_found", "patient_not_found",
                "permission_denied", "permission_denied", "permission_denied", "permission_denied");
    }

    @Test
    void aFileThatCannotBeAttachedIsRefusedWithoutAnyWrite() throws Exception {
        upload(doctor(DOCTOR), new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[0]),
                "pat-001", "cons-002").andExpect(status().isBadRequest());
        upload(doctor(DOCTOR), new MockMultipartFile("file", "a.txt", "text/plain", "x".getBytes()),
                "pat-001", "cons-002").andExpect(status().isBadRequest());
        upload(doctor(DOCTOR), pdf("..pdf"), "pat-001", "cons-002").andExpect(status().isBadRequest());
        upload(doctor(DOCTOR), pdf("a.pdf"), "pat-001", "not an id!").andExpect(status().isBadRequest());
        mvc.perform(multipart(FILES).file(pdf("a.pdf")).param("encounter", "cons-002").with(doctor(DOCTOR)))
                .andExpect(status().isBadRequest());

        // A name that is taken is never overwritten.
        when(minio.exists("patient-pat-001/consult-cons-002/a.pdf")).thenReturn(true);
        upload(doctor(DOCTOR), pdf("a.pdf"), "pat-001", "cons-002").andExpect(status().isConflict());

        verify(minio, never()).store(anyString(), any(), anyLong(), anyString());
        assertThat(audits.findAll()).singleElement()
                .satisfies(event -> assertThat(event.reason()).isEqualTo("file_already_exists"));
    }

    // --- POST DocumentReference ----------------------------------------------------------------------------

    @Test
    void anUploadedFileIsAttachedToTheConsultationAndReadsBackInTheDossier() throws Exception {
        when(minio.exists(KEY)).thenReturn(true);
        when(minio.exists("patient-pat-001/consult-cons-002/scan.dcm")).thenReturn(true);

        reference(doctor(DOCTOR), body("pat-001", "cons-002", "lab_report", "application/pdf", KEY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", DOCUMENT_REFERENCE + "/doc-cons002-01"))
                .andExpect(jsonPath("$.resourceType").value("DocumentReference"))
                .andExpect(jsonPath("$.id").value("doc-cons002-01"))
                .andExpect(jsonPath("$.status").value("current"))
                .andExpect(jsonPath("$.type.coding[0].code").value("lab_report"))
                .andExpect(jsonPath("$.subject.reference").value("Patient/pat-001"))
                .andExpect(jsonPath("$.author[0].reference").value("Practitioner/" + DOCTOR))
                .andExpect(jsonPath("$.content[0].attachment.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.content[0].attachment.url").value(DocumentReferenceMapper.FILES_URL + KEY))
                .andExpect(jsonPath("$.context.encounter[0].reference").value("Encounter/cons-002"));
        // The next one is numbered after the first.
        reference(doctor(DOCTOR), body("pat-001", "cons-002", "imaging", "application/dicom",
                "patient-pat-001/consult-cons-002/scan.dcm")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("doc-cons002-02"));

        Consultation stored = stored("cons-002");
        assertThat(stored.attachedDocuments()).hasSize(2);
        assertThat(stored.attachedDocuments().get(0)).satisfies(document -> {
            assertThat(document.id()).isEqualTo("doc-cons002-01");
            assertThat(document.type()).isEqualTo("lab_report");
            assertThat(document.format()).isEqualTo("pdf");
            assertThat(document.storageKey()).isEqualTo(KEY);
            assertThat(document.uploadedBy()).isEqualTo(DOCTOR);
            assertThat(document.uploadedAt()).isNotNull();
            assertThat(document.description()).isEqualTo("Bilan sanguin");
        });
        // Stored as the read side expects it: "id" and "storage_key".
        Document raw = mongo.findById("cons-002", Document.class, "consultations");
        Document first = raw.getList("attached_documents", Document.class).get(0);
        assertThat(first.getString("id")).isEqualTo("doc-cons002-01");
        assertThat(first.getString("storage_key")).isEqualTo(KEY);
        assertThat(stored.status()).isEqualTo("in-progress");

        assertThat(audits.findAll()).hasSize(2).allSatisfy(event -> {
            assertThat(event.outcome()).isEqualTo("0");
            assertThat(event.scope()).isEqualTo("documentreference.write");
            assertThat(event.reason()).isEqualTo("documentreference_created");
        });
        assertThat(audits.findAll().get(0).entity())
                .isEqualTo(new AuditEvent.EntityRef("DocumentReference", "doc-cons002-01", "pat-001"));

        mvc.perform(get("/fhir/v1/mdp/Patient/pat-001/$everything").with(doctor(DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entry[?(@.resource.id=='doc-cons002-01')].resource.content[0].attachment.url")
                        .value(DocumentReferenceMapper.FILES_URL + KEY));
    }

    @Test
    void aReferenceThatDoesNotMatchAnUploadedFileOfThisConsultationIsRefused() throws Exception {
        when(minio.exists(anyString())).thenReturn(true);

        // Another patient's folder, another consultation's folder.
        reference(doctor(DOCTOR), body("pat-001", "cons-002", "other", "application/pdf",
                "patient-pat-002/consult-cons-002/bilan.pdf")).andExpect(status().isBadRequest());
        reference(doctor(DOCTOR), body("pat-001", "cons-002", "other", "application/pdf",
                "patient-pat-001/consult-cons-009/bilan.pdf")).andExpect(status().isBadRequest());
        // Nothing was uploaded under that key.
        when(minio.exists(KEY)).thenReturn(false);
        reference(doctor(DOCTOR), body("pat-001", "cons-002", "other", "application/pdf", KEY))
                .andExpect(status().isBadRequest());
        // Attached once, not twice.
        when(minio.exists(KEY)).thenReturn(true);
        reference(doctor(DOCTOR), body("pat-001", "cons-002", "other", "application/pdf", KEY))
                .andExpect(status().isCreated());
        reference(doctor(DOCTOR), body("pat-001", "cons-002", "other", "application/pdf", KEY))
                .andExpect(status().isConflict());

        assertThat(stored("cons-002").attachedDocuments()).hasSize(1);
        assertThat(audits.findAll()).extracting(AuditEvent::reason).containsExactlyInAnyOrder("storage_key_mismatch",
                "storage_key_mismatch", "file_not_uploaded", "documentreference_created", "file_already_attached");
    }

    @Test
    void aReferenceIsRefusedWhenTheCallerOrTheConsultationDoesNotAllowIt() throws Exception {
        when(minio.exists(anyString())).thenReturn(true);

        reference(doctor(OTHER_DOCTOR), body("pat-001", "cons-002", "other", "application/pdf", KEY))
                .andExpect(status().isForbidden());
        reference(doctor(DOCTOR), body("pat-001", "cons-001", "other", "application/pdf",
                "patient-pat-001/consult-cons-001/bilan.pdf")).andExpect(status().isForbidden());
        reference(doctor(DOCTOR), body("pat-001", "cons-003", "other", "application/pdf",
                "patient-pat-001/consult-cons-003/bilan.pdf")).andExpect(status().isConflict());
        reference(doctor(DOCTOR), body("pat-001", "cons-404", "other", "application/pdf", KEY))
                .andExpect(status().isNotFound());
        // A patient other than the consultation's.
        reference(doctor(DOCTOR), body("pat-002", "cons-002", "other", "application/pdf", KEY))
                .andExpect(status().isBadRequest());
        for (String role : List.of("RECEPTIONNISTE", "PHARMACIEN", "PATIENT", "ANALYSTE_CERT")) {
            reference(jwt().jwt(token -> token.claim("uid", "42").claim("roles", List.of(role))),
                    body("pat-001", "cons-002", "other", "application/pdf", KEY)).andExpect(status().isForbidden());
        }
        mvc.perform(post(DOCUMENT_REFERENCE).contentType("application/fhir+json")
                .content(body("pat-001", "cons-002", "other", "application/pdf", KEY)))
                .andExpect(status().isUnauthorized());

        assertThat(stored("cons-002").attachedDocuments()).isEmpty();
        assertThat(audits.findAll()).hasSize(9).allSatisfy(event -> assertThat(event.outcome()).isEqualTo("4"));
    }

    @Test
    void aMalformedReferenceIsRefusedWithoutAudit() throws Exception {
        when(minio.exists(anyString())).thenReturn(true);

        reference(doctor(DOCTOR), "{").andExpect(status().isBadRequest());
        reference(doctor(DOCTOR), body("pat-001", "cons-002", "scan", "application/pdf", KEY))
                .andExpect(status().isBadRequest());
        reference(doctor(DOCTOR), body("pat-001", "cons-002", "other", "text/plain", KEY))
                .andExpect(status().isBadRequest());
        reference(doctor(DOCTOR), """
                {"resourceType":"DocumentReference","type":{"coding":[{"code":"other"}]},
                 "subject":{"reference":"Patient/pat-001"}}
                """).andExpect(status().isBadRequest());

        assertThat(stored("cons-002").attachedDocuments()).isEmpty();
        assertThat(audits.count()).isZero();
    }

    // --- helpers -------------------------------------------------------------------------------------------

    private ResultActions upload(JwtRequestPostProcessor caller, MockMultipartFile file, String patient,
                                 String encounter) throws Exception {
        return mvc.perform(multipart(FILES).file(file).param("patient", patient).param("encounter", encounter)
                .with(caller));
    }

    private ResultActions reference(JwtRequestPostProcessor caller, String body) throws Exception {
        return mvc.perform(post(DOCUMENT_REFERENCE).with(caller).contentType("application/fhir+json").content(body));
    }

    private Consultation stored(String id) {
        return consultations.findById(id).orElseThrow();
    }

    private static MockMultipartFile pdf(String name) {
        return new MockMultipartFile("file", name, "application/pdf", "PDF-BYTES".getBytes(StandardCharsets.UTF_8));
    }

    private static String body(String patientId, String consultationId, String type, String contentType, String key) {
        return """
                {"resourceType":"DocumentReference","status":"current",
                 "type":{"coding":[{"code":"%s"}]},
                 "subject":{"reference":"Patient/%s"},
                 "description":"Bilan sanguin",
                 "content":[{"attachment":{"contentType":"%s","url":"%s%s"}}],
                 "context":{"encounter":[{"reference":"Encounter/%s"}]}}
                """.formatted(type, patientId, contentType, DocumentReferenceMapper.FILES_URL, key, consultationId);
    }

    private static JwtRequestPostProcessor doctor(String inpe) {
        return jwt().jwt(token -> token.claim("uid", "9").claim("roles", List.of("MEDECIN")).claim("inpe", inpe));
    }

    private static Consultation consultation(String id, String status, String inpe) {
        return new Consultation(id, "pat-001", status, "AMB", null, "Contrôle", START, null,
                inpe == null ? null : new Consultation.Doctor(inpe, "Benali", "Nadia", null),
                new Consultation.Organization("CHU-RAB-01", "CHU", "hospital"),
                List.of(), List.of(), List.of(), List.of(), null, List.of());
    }
}
