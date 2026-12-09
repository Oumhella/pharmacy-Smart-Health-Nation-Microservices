package com.g4.msmdpclinique.fhir.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.web.BadRequestException;
import com.g4.msmdpclinique.web.dto.fhir.FhirDocumentReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentReferenceMapperTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final DocumentReferenceMapper mapper = new DocumentReferenceMapper();

    private static final String KEY = "patient-pat-001/consult-cons-042/bilan.pdf";

    private static FhirDocumentReference payload(String type, String contentType, String url, String status)
            throws Exception {
        return JSON.readValue("""
                {"resourceType":"DocumentReference","status":%s,
                 "type":{"coding":[{"code":%s}]},
                 "subject":{"reference":"Patient/pat-001"},
                 "description":"Bilan sanguin",
                 "content":[{"attachment":{"contentType":%s,"url":%s}}],
                 "context":{"encounter":[{"reference":"Encounter/cons-042"}]}}
                """.formatted(quoted(status), quoted(type), quoted(contentType), quoted(url)),
                FhirDocumentReference.class);
    }

    private static String quoted(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    @Test
    void theReferencedPatientEncounterFileAndFormatAreRead() throws Exception {
        FhirDocumentReference resource = payload("lab_report", "application/pdf",
                DocumentReferenceMapper.FILES_URL + KEY, "current");

        assertThat(mapper.patientId(resource)).isEqualTo("pat-001");
        assertThat(mapper.encounterId(resource)).isEqualTo("cons-042");
        // S4 gives the id, the upload time and the author itself.
        assertThat(mapper.fromFhir(resource)).isEqualTo(new Consultation.AttachedDocument(null, "lab_report", "pdf",
                KEY, null, null, "Bilan sanguin"));
    }

    @Test
    void theBareKeyOfAnUploadIsAcceptedAsWellAsTheUrl() throws Exception {
        assertThat(mapper.fromFhir(payload("imaging", "image/png", KEY, null)).storageKey()).isEqualTo(KEY);
    }

    @Test
    void whatTheMapperWritesItReadsBack() throws Exception {
        FhirDocumentReference written = mapper.toFhir(new Consultation.AttachedDocument("doc-cons042-01", "lab_report",
                "dicom", KEY, null, "INPE000000042", "Scan"), "pat-001", "cons-042");

        Consultation.AttachedDocument read = mapper.fromFhir(written);

        assertThat(read.storageKey()).isEqualTo(KEY);
        assertThat(read.format()).isEqualTo("dicom");
        assertThat(read.type()).isEqualTo("lab_report");
    }

    static Stream<Arguments> unacceptable() throws Exception {
        String url = DocumentReferenceMapper.FILES_URL + KEY;
        return Stream.of(
                Arguments.of("unknown type", payload("scan", "application/pdf", url, null)),
                Arguments.of("no type", payload(null, "application/pdf", url, null)),
                Arguments.of("unknown content type", payload("other", "text/plain", url, null)),
                Arguments.of("no content type", payload("other", null, url, null)),
                Arguments.of("no url", payload("other", "application/pdf", null, null)),
                Arguments.of("key that climbs out", payload("other", "application/pdf",
                        DocumentReferenceMapper.FILES_URL + "patient-pat-001/../patient-pat-002/x.pdf", null)),
                Arguments.of("absolute key", payload("other", "application/pdf", "/etc/passwd", null)),
                Arguments.of("another status", payload("other", "application/pdf", url, "entered-in-error")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unacceptable")
    void anUnusableReferenceIsRefused(String name, FhirDocumentReference resource) {
        assertThatThrownBy(() -> mapper.fromFhir(resource)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void thePatientAndTheEncounterAreMandatory() throws Exception {
        FhirDocumentReference noContext = JSON.readValue("""
                {"resourceType":"DocumentReference","subject":{"reference":"Patient/pat-001"}}
                """, FhirDocumentReference.class);

        assertThatThrownBy(() -> mapper.encounterId(noContext)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> mapper.patientId(JSON.readValue("{\"resourceType\":\"DocumentReference\"}",
                FhirDocumentReference.class))).isInstanceOf(BadRequestException.class);
    }
}
