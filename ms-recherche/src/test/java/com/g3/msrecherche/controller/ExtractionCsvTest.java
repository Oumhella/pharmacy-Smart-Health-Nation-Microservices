package com.g3.msrecherche.controller;

import com.g3.msrecherche.dto.extraction.ExtractionResponse;
import com.g3.msrecherche.dto.perimetre.Domaine;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ExtractionCsvTest {

    @Test
    void enTeteEtLignesDansLOrdreDesColonnes() {
        Map<String, Object> ligne = new HashMap<>();
        ligne.put("region", "FES");
        ligne.put("value_as_number", new BigDecimal("7.2"));
        ligne.put("unit_source_value", null);
        ExtractionResponse extraction = new ExtractionResponse(1L, 1L, Domaine.MEASUREMENT,
                List.of("region", "value_as_number", "unit_source_value"), List.of(ligne), 1, false, 10, Instant.now());

        assertThat(ExtractionCsv.ecrire(extraction))
                .isEqualTo("\uFEFFregion,value_as_number,unit_source_value\r\nFES,7.2,\r\n");
    }

    @Test
    void lesCaracteresSpeciauxSontEchappes() {
        assertThat(ExtractionCsv.cellule("a,b")).isEqualTo("\"a,b\"");
        assertThat(ExtractionCsv.cellule("dit \"oui\"")).isEqualTo("\"dit \"\"oui\"\"\"");
        assertThat(ExtractionCsv.cellule("http://loinc.org|4548-4")).isEqualTo("http://loinc.org|4548-4");
    }

    @Test
    void lesFormulesSontNeutraliseesMaisPasLesNombres() {
        assertThat(ExtractionCsv.cellule("=HYPERLINK(\"x\")")).startsWith("\"'=HYPERLINK");
        assertThat(ExtractionCsv.cellule("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        assertThat(ExtractionCsv.cellule(new BigDecimal("-1.5"))).isEqualTo("-1.5");
    }
}
