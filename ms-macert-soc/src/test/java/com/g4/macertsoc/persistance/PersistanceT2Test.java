package com.g4.macertsoc.persistance;

import com.g4.macertsoc.incident.ClasseRisqueIa;
import com.g4.macertsoc.incident.DecisionS2;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.GroupePlateforme;
import com.g4.macertsoc.incident.OrigineIncident;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.StatutRecommandation;
import com.g4.macertsoc.incident.TypeEvenement;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.persistance.depot.AuditM4Depot;
import com.g4.macertsoc.persistance.depot.CleIdempotenceDepot;
import com.g4.macertsoc.persistance.depot.DecisionS2RecueDepot;
import com.g4.macertsoc.persistance.depot.EvenementSecuriteDepot;
import com.g4.macertsoc.persistance.depot.HistoriqueIncidentDepot;
import com.g4.macertsoc.persistance.depot.IncidentDepot;
import com.g4.macertsoc.persistance.depot.MessageIncidentDepot;
import com.g4.macertsoc.persistance.depot.OutboxM2Depot;
import com.g4.macertsoc.persistance.depot.PieceJointeDepot;
import com.g4.macertsoc.persistance.depot.RecommandationDepot;
import com.g4.macertsoc.persistance.depot.ReferentDepot;
import com.g4.macertsoc.persistance.depot.SourceAutoriseeDepot;
import com.g4.macertsoc.persistance.entite.AuditM4;
import com.g4.macertsoc.persistance.entite.CleIdempotence;
import com.g4.macertsoc.persistance.entite.DecisionS2Recue;
import com.g4.macertsoc.persistance.entite.EvenementSecurite;
import com.g4.macertsoc.persistance.entite.HistoriqueIncident;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.MessageIncident;
import com.g4.macertsoc.persistance.entite.OutboxM2;
import com.g4.macertsoc.persistance.entite.PieceJointe;
import com.g4.macertsoc.persistance.entite.Recommandation;
import com.g4.macertsoc.persistance.entite.Referent;
import com.g4.macertsoc.persistance.entite.SourceAutorisee;
import com.g4.macertsoc.securite.JetonsDeTest;
import com.g4.macertsoc.securite.RolePlateforme;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * T2 : validation des migrations Flyway, des 12 tables, du verrou optimiste ({@link EntiteVersionnee})
 * et de l'immutabilité de l'historique.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(JetonsDeTest.class)
class PersistanceT2Test {

    @Autowired
    IncidentDepot incidentDepot;
    @Autowired
    HistoriqueIncidentDepot historiqueDepot;
    @Autowired
    MessageIncidentDepot messageDepot;
    @Autowired
    PieceJointeDepot pieceJointeDepot;
    @Autowired
    EvenementSecuriteDepot evenementDepot;
    @Autowired
    RecommandationDepot recommandationDepot;
    @Autowired
    ReferentDepot referentDepot;
    @Autowired
    SourceAutoriseeDepot sourceDepot;
    @Autowired
    AuditM4Depot auditM4Depot;
    @Autowired
    OutboxM2Depot outboxM2Depot;
    @Autowired
    DecisionS2RecueDepot decisionS2Depot;
    @Autowired
    CleIdempotenceDepot idempotenceDepot;
    @Autowired
    EntityManager entityManager;
    @Autowired
    TransactionTemplate transactions;
    @Autowired
    JdbcTemplate jdbc;

    @Test
    void sourcesInitialesChargeesParFlyway() {
        List<SourceAutorisee> sources = sourceDepot.findAllByOrderByGroupeAscServiceAsc();
        assertThat(sources).hasSize(7);

        SourceAutorisee fraude = sourceDepot.findByService("ms-ia-fraude").orElseThrow();
        assertThat(fraude.isActive()).isTrue();
        assertThat(fraude.getGroupe()).isEqualTo(GroupePlateforme.G1);
        assertThat(fraude.autorise(TypeEvenement.COMPTE_COMPROMIS)).isTrue();
        assertThat(fraude.autorise(TypeEvenement.USURPATION)).isTrue();
        assertThat(fraude.autorise(TypeEvenement.HAMECONNAGE)).isFalse();
        assertThat(fraude.getVersion()).isZero();
    }

    @Test
    void sequencesCreeesEtFonctionnelles() {
        for (String seq : List.of(
                "incident_numero_seq",
                "evenement_numero_seq",
                "recommandation_numero_seq",
                "audit_m4_numero_seq",
                "piece_jointe_numero_seq")) {
            Long valeur = jdbc.queryForObject("SELECT NEXT VALUE FOR " + seq, Long.class);
            assertThat(valeur).isNotNull().isPositive();
        }
    }

    @Test
    void persisterEtRelireLesDouzeEntites() {
        Instant t = Instant.parse("2026-12-03T09:00:00Z");

        Incident inc = incidentDepot.saveAndFlush(new Incident(
                "INC-2026-9001",
                TypeIncident.INCIDENT_IA,
                "RadioScan : tumeurs non détectées",
                "3 tumeurs confirmées non signalées",
                Gravite.GRAVE,
                OrigineIncident.DECLARATION,
                "CHU_TETOUAN",
                "1187",
                t.minus(30, ChronoUnit.MINUTES),
                t,
                t.plus(4, ChronoUnit.HOURS),
                t));
        assertThat(inc.getId()).isNotNull();
        assertThat(inc.getVersion()).isZero();

        historiqueDepot.save(new HistoriqueIncident(inc, t, "1187", "Déclaration reçue", false, false));
        historiqueDepot.save(new HistoriqueIncident(inc, t.plusSeconds(5), "S3", "Enquête M4 interne", true, true));
        assertThat(historiqueDepot.findByIncidentIdOrderByDateActionAsc(inc.getId())).hasSize(2);
        assertThat(historiqueDepot.findByIncidentIdAndInterneFalseOrderByDateActionAsc(inc.getId())).hasSize(1);

        MessageIncident msg = messageDepot.save(new MessageIncident(
                inc, "2210", RolePlateforme.ANALYSTE_CERT, "Pouvez-vous joindre les logs ?", t));
        assertThat(msg.getId()).isNotNull();

        PieceJointe pj = pieceJointeDepot.save(new PieceJointe(
                "PJ-9001-1", inc, "journaux.log", "text/plain", "log", 1024L,
                "4b1d0000000000000000000000000000000000000000000000000000000007cc",
                "2026/12/pj-9001-1", "1187", t));
        assertThat(pieceJointeDepot.findByIdentifiant("PJ-9001-1")).isPresent();
        assertThat(pj.getVersion()).isZero();

        EvenementSecurite evt = evenementDepot.save(new EvenementSecurite(
                "EVT-2026-90001", "ms-ia-fraude", TypeEvenement.COMPTE_COMPROMIS, Gravite.GRAVE,
                t, t, "1042", "CHU_TETOUAN", "FSE", "140 FSE en 20 min",
                List.of("FSE-2026-00412", "FSE-2026-00413"), inc, false));
        EvenementSecurite evtRelu = evenementDepot.findByEvenementId(evt.getEvenementId()).orElseThrow();
        assertThat(evtRelu.getReferences()).containsExactly("FSE-2026-00412", "FSE-2026-00413");

        Recommandation recoGroupe = recommandationDepot.save(Recommandation.pourGroupe(
                "REC-2026-9001", inc, GroupePlateforme.G1, "ms-identite-ins",
                "Suspendre le compte 1042", "Compte compromis", t.plus(24, ChronoUnit.HOURS), "2210", t));
        Recommandation recoEtab = recommandationDepot.save(Recommandation.pourEtablissement(
                "REC-2026-9002", inc, "CHU_TETOUAN",
                "Isoler RadioScan v2.1", "IA défaillante", t.plus(24, ChronoUnit.HOURS), "2210", t));
        assertThat(recoGroupe.getStatut()).isEqualTo(StatutRecommandation.A_FAIRE);
        assertThat(recoEtab.getEtablissementId()).isEqualTo("CHU_TETOUAN");

        Referent ref = referentDepot.save(new Referent(
                "2047", GroupePlateforme.G1, "ms-identite-ins", false, "1001", t));
        assertThat(referentDepot.findByUid(ref.getUid())).hasSize(1);

        AuditM4 audit = auditM4Depot.save(new AuditM4(
                "AUD-2026-9001", inc, "1042",
                t.minus(1, ChronoUnit.DAYS), t, "Vérification des accès nocturnes",
                "2210", t, List.of(new AccesM4(t, "R", "Patient/REF-1", "CHU_TETOUAN", "185.xx.xx.12"))));
        AuditM4 auditRelu = auditM4Depot.findByAuditId(audit.getAuditId()).orElseThrow();
        assertThat(auditRelu.getNbResultats()).isEqualTo(1);
        assertThat(auditRelu.getAcces()).hasSize(1);
        assertThat(auditRelu.getAcces().getFirst().dossierRef()).isEqualTo("Patient/REF-1");

        OutboxM2 outbox = outboxM2Depot.save(new OutboxM2(
                inc, inc.getNumero(), "RADIOSCAN", "CERT-IA-2026-014", ClasseRisqueIa.ELEVE,
                Gravite.GRAVE, "CHU_TETOUAN", t, "3 tumeurs non détectées", t));
        assertThat(outboxM2Depot.findByIncidentNumero("INC-2026-9001")).isPresent();
        assertThat(outbox.getVersion()).isZero();

        DecisionS2Recue decision = decisionS2Depot.save(new DecisionS2Recue(
                inc, "DOS-CERT-2026-077", "RADIOSCAN", "CERT-IA-2026-014",
                DecisionS2.SUSPENDU, t, "Suspension préventive", t, "ms-certification-dm-ia"));
        assertThat(decisionS2Depot.findByIncidentIdOrderByDateDecisionDesc(inc.getId())).containsExactly(decision);

        CleIdempotence cle = idempotenceDepot.save(new CleIdempotence(
                "ms-ia-fraude", "cle-9001", "POST", "/api/v1/macert/evenements",
                "abc123", 202, "{\"evenement_id\":\"EVT-2026-90001\"}",
                "application/json", t, t.plus(7, ChronoUnit.DAYS)));
        assertThat(idempotenceDepot.findByAppelantSubAndCle("ms-ia-fraude", cle.getCle())).isPresent();
    }

    @Test
    void verrouOptimisteDeclencheSurModificationConcurrente() {
        Instant t = Instant.parse("2026-12-03T10:00:00Z");
        Incident initial = incidentDepot.saveAndFlush(new Incident(
                "INC-2026-9002", TypeIncident.CYBERATTAQUE, "Intrusion", "Détails",
                Gravite.MOYEN, OrigineIncident.DECLARATION, "CHU_FES", "1187",
                t, t, t.plus(4, ChronoUnit.HOURS), t));

        Incident copieA = incidentDepot.findById(initial.getId()).orElseThrow();
        Incident copieB = incidentDepot.findById(initial.getId()).orElseThrow();

        copieA.setStatut(StatutIncident.QUALIFIE);
        copieA.setModifieLe(t.plusSeconds(10));
        incidentDepot.saveAndFlush(copieA);

        copieB.setAnalysteUid("2210");
        copieB.setModifieLe(t.plusSeconds(20));
        assertThatThrownBy(() -> incidentDepot.saveAndFlush(copieB))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void historiqueEstNonModifiable() {
        Instant t = Instant.parse("2026-12-03T11:00:00Z");
        Incident inc = incidentDepot.saveAndFlush(new Incident(
                "INC-2026-9003", TypeIncident.AUTRE, "Test historique", "Détails",
                Gravite.FAIBLE, OrigineIncident.DECLARATION, "CHU_FES", "1187",
                t, t, t.plus(4, ChronoUnit.HOURS), t));

        HistoriqueIncident entree = historiqueDepot.save(
                new HistoriqueIncident(inc, t, "1187", "Entrée immuable", false, false));

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            HistoriqueIncident charge = entityManager.find(HistoriqueIncident.class, entree.getId());
            entityManager.remove(charge);
            entityManager.flush();
        })).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void contraintesDeBaseRespectees() {
        Instant t = Instant.parse("2026-12-03T12:00:00Z");
        Incident inc = incidentDepot.saveAndFlush(new Incident(
                "INC-2026-9004", TypeIncident.RANCONGICIEL, "Postes chiffrés", "Détails",
                Gravite.CRITIQUE, OrigineIncident.DECLARATION, "CHU_TETOUAN", "1187",
                t, t, t.plus(30, ChronoUnit.MINUTES), t));

        // Extension non autorisée refusée par contrainte CHECK
        assertThatThrownBy(() -> pieceJointeDepot.saveAndFlush(new PieceJointe(
                "PJ-9004-1", inc, "virus.exe", "application/octet-stream", "exe", 100L,
                "0000000000000000000000000000000000000000000000000000000000000000",
                "2026/12/pj", "1187", t)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}

