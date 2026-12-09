package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.web.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The name a client gives a file ends up in a storage key and a URL: it must stay inside its folder. */
class FileWriteServiceTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "bilan.pdf | bilan.pdf",
            "Bilan Sanguin (1).pdf | Bilan_Sanguin__1_.pdf",
            "../../etc/passwd.pdf | passwd.pdf",
            "C:\\scans\\irm.png | irm.png",
            "dossier/2026/scan.dcm | scan.dcm",
            "é à.pdf | ___.pdf"})
    void onlyTheLastSegmentIsKeptAndItsOddCharactersAreReplaced(String given, String expected) {
        assertThat(FileWriteService.safeFilename(given)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"", "  ", "..", "...pdf", ".hidden", "a..b.pdf", "folder/"})
    void aNameThatIsEmptyHiddenOrClimbingIsRefused(String given) {
        assertThatThrownBy(() -> FileWriteService.safeFilename(given)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void aMissingNameIsRefused() {
        assertThatThrownBy(() -> FileWriteService.safeFilename(null)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void aVeryLongNameKeepsItsEnd() {
        String name = FileWriteService.safeFilename("x".repeat(300) + ".pdf");

        assertThat(name).hasSize(120).endsWith(".pdf");
    }

    @Test
    void theFolderOfAFileIsItsPatientAndConsultation() {
        assertThat(FileWriteService.keyPrefix("pat-001", "cons-042")).isEqualTo("patient-pat-001/consult-cons-042/");
    }
}
