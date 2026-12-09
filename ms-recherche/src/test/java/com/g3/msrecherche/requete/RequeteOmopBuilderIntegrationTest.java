package com.g3.msrecherche.requete;

import com.g3.msrecherche.dto.perimetre.Domaine;
import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.dto.perimetre.Periode;
import com.g3.msrecherche.dto.perimetre.Region;
import com.g3.msrecherche.dto.perimetre.Sexe;
import com.g3.msrecherche.entrepot.EntrepotOmopTestContainer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Le SQL généré s'exécute sur le vrai schéma de l'entrepôt, avec le rôle ms_recherche_ro, et sélectionne
 * les bons patients. Jeu de données : person_id = 1 existe dans 3 régions (patients différents).
 */
@Testcontainers(disabledWithoutDocker = true)
class RequeteOmopBuilderIntegrationTest {

    private static final String DIABETE = "http://snomed.info/sct|44054006";
    private static final String ASTHME = "http://snomed.info/sct|195967001";
    private static final String HBA1C = "http://loinc.org|4548-4";

    @Container
    static final PostgreSQLContainer<?> ENTREPOT = EntrepotOmopTestContainer.creer();

    private static NamedParameterJdbcTemplate lectureSeule;
    private final RequeteOmopBuilder builder = new RequeteOmopBuilder();

    @BeforeAll
    static void donnees() {
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(
                ENTREPOT.getJdbcUrl(), ENTREPOT.getUsername(), ENTREPOT.getPassword()));
        // Fès : 1 = femme 40-44 diabétique en 2024 ; 2 = homme 40-44, visite seule ; 3 = diabète en 2019 seulement
        personne(admin, "region_fes", 1, 8532, "40-44");
        personne(admin, "region_fes", 2, 8507, "40-44");
        personne(admin, "region_fes", 3, 8532, "70-74");
        visite(admin, "region_fes", 1, "2024-03-01");
        visite(admin, "region_fes", 2, "2024-05-01");
        diagnostic(admin, "region_fes", 1, DIABETE, "2024-03-01");
        diagnostic(admin, "region_fes", 1, ASTHME, "2024-04-01");
        diagnostic(admin, "region_fes", 3, DIABETE, "2019-01-01");
        // Rabat : 1 = homme 45-49 diabétique le 31/12/2024 (dernier jour inclus), avec une HbA1c
        personne(admin, "region_rabat", 1, 8507, "45-49");
        visite(admin, "region_rabat", 1, "2024-12-31");
        diagnostic(admin, "region_rabat", 1, DIABETE, "2024-12-31");
        admin.update("INSERT INTO region_rabat.measurement (person_id, measurement_source_value, measurement_datetime, "
                + "value_as_number, unit_source_value) VALUES (1, ?, '2024-12-31T10:00:00Z', 7.2, '%')", HBA1C);
        admin.update("INSERT INTO region_rabat.measurement (person_id, measurement_source_value, measurement_datetime, "
                + "value_as_number) VALUES (1, 'http://loinc.org|2160-0', '2024-12-31T10:00:00Z', 1.1)");
        // Tanger : diabétique, mais région non demandée
        personne(admin, "region_tanger", 1, 8532, "40-44");
        diagnostic(admin, "region_tanger", 1, DIABETE, "2024-06-01");

        lectureSeule = new NamedParameterJdbcTemplate(new DriverManagerDataSource(
                ENTREPOT.getJdbcUrl(), "ms_recherche_ro", EntrepotOmopTestContainer.MOT_DE_PASSE_RO));
    }

    private static PerimetreRecherche perimetre(Set<Sexe> sexes, Set<String> diagnostics, Set<String> mesures) {
        return new PerimetreRecherche(Set.of(Region.FES_MEKNES, Region.RABAT_SALE_KENITRA),
                new Periode(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31)),
                sexes, Set.of(), diagnostics, mesures, Set.of(), Set.of(Domaine.values()));
    }

    private long compter(PerimetreRecherche perimetre) {
        RequeteOmop requete = builder.comptage(perimetre);
        return lectureSeule.queryForObject(requete.sql(), requete.parametres(), Long.class);
    }

    private List<Map<String, Object>> extraire(PerimetreRecherche perimetre, Domaine domaine, int limite) {
        RequeteOmop requete = builder.extraction(perimetre, domaine, limite);
        return lectureSeule.queryForList(requete.sql(), requete.parametres());
    }

    @Test
    void laCohorteSuitLesDiagnosticsLaPeriodeEtLesRegions() {
        // Fès 1 et Rabat 1 (dernier jour inclus) ; pas Fès 3 (2019), pas Tanger (région)
        assertThat(compter(perimetre(Set.of(), Set.of(DIABETE), Set.of()))).isEqualTo(2);
        assertThat(compter(perimetre(Set.of(Sexe.FEMME), Set.of(DIABETE), Set.of()))).isEqualTo(1);
    }

    @Test
    void sansDiagnosticLaCohorteEstLesPatientsAvecUneVisite() {
        assertThat(compter(perimetre(Set.of(), Set.of(), Set.of()))).isEqualTo(3);
    }

    @Test
    void lExtractionRespecteLeCoupleRegionPatient() {
        List<Map<String, Object>> diagnostics = extraire(perimetre(Set.of(), Set.of(DIABETE), Set.of()),
                Domaine.CONDITION, 100);

        // Seulement les codes demandés (pas l'asthme), et rien de Tanger malgré person_id = 1
        assertThat(diagnostics).extracting(l -> l.get("region") + "/" + l.get("person_id"))
                .containsExactly("fes/1", "rabat/1");
        assertThat(diagnostics).allSatisfy(l -> assertThat(l.get("condition_source_value")).isEqualTo(DIABETE));
    }

    @Test
    void lesMesuresSontRestreintesAuxCodesDemandes() {
        List<Map<String, Object>> mesures = extraire(perimetre(Set.of(), Set.of(DIABETE), Set.of(HBA1C)),
                Domaine.MEASUREMENT, 100);

        assertThat(mesures).singleElement().satisfies(l -> {
            assertThat(l.keySet()).containsExactly("region", "measurement_id", "person_id",
                    "measurement_source_value", "measurement_datetime", "value_as_number", "unit_source_value");
            assertThat(l.get("measurement_source_value")).isEqualTo(HBA1C);
        });
    }

    @Test
    void laLimiteRenvoieUneLigneDePlus() {
        assertThat(extraire(perimetre(Set.of(), Set.of(), Set.of()), Domaine.PERSON, 1)).hasSize(2);
    }

    @Test
    void lesStatistiquesDonnentTotalEtRepartitions() {
        RequeteOmop requete = builder.statistiques(perimetre(Set.of(), Set.of(DIABETE), Set.of()));
        List<Map<String, Object>> lignes = lectureSeule.queryForList(requete.sql(), requete.parametres());

        assertThat(lignes.get(0)).containsEntry("effectif", 2L).containsEntry("region", null);
        assertThat(lignes).filteredOn(l -> l.get("region") != null)
                .extracting(l -> l.get("region") + "=" + l.get("effectif"))
                .containsExactly("fes=1", "rabat=1");
    }

    @Test
    void uneValeurMalveillanteNeRenvoieRien() {
        assertThat(compter(perimetre(Set.of(), Set.of("x' OR '1'='1"), Set.of()))).isZero();
    }

    private static void personne(JdbcTemplate admin, String region, long id, int sexe, String tranche) {
        admin.update("INSERT INTO " + region + ".person (person_id, person_source_value, gender_concept_id, tranche_age)"
                + " VALUES (?, ?, ?, ?)", id, region + "-P" + id, sexe, tranche);
    }

    private static void visite(JdbcTemplate admin, String region, long personId, String jour) {
        admin.update("INSERT INTO " + region + ".visit_occurrence (person_id, visit_start_datetime) "
                + "VALUES (?, ?::date + time '10:00' AT TIME ZONE 'UTC')", personId, jour);
    }

    private static void diagnostic(JdbcTemplate admin, String region, long personId, String code, String jour) {
        admin.update("INSERT INTO " + region + ".condition_occurrence (person_id, condition_source_value, "
                + "condition_start_datetime) VALUES (?, ?, ?::date + time '10:00' AT TIME ZONE 'UTC')",
                personId, code, jour);
    }
}
