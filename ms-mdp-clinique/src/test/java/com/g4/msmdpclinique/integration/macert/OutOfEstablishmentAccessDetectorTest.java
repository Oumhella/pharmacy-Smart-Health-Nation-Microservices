package com.g4.msmdpclinique.integration.macert;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.AbstractMongoIntegrationTest;
import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.entity.Consultation;
import com.g4.msmdpclinique.integration.macert.MacertTestSupport.MutableClock;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** S3's {@code ACCES_HORS_ETABLISSEMENT} rule against a real MongoDB, with a clock the test controls. */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
class OutOfEstablishmentAccessDetectorTest extends AbstractMongoIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-06-10T12:00:00Z");
    private static final String HERE = "CHU-RAB-01";
    private static final String ELSEWHERE = "CHU-FES-01";
    private static final String DESK = "uid-desk-1";

    @Autowired MongoTemplate mongo;
    @Autowired AuditEventRepository audits;
    @Autowired ConsultationRepository consultations;
    @Autowired MacertAlertRepository alerts;
    @Autowired ObjectMapper json;

    private int seq;

    @BeforeEach
    void reset() {
        audits.deleteAll();
        consultations.deleteAll();
        alerts.deleteAll();
        seq = 0;
    }

    private OutOfEstablishmentAccessDetector detector(MutableClock clock, String secret) {
        return new OutOfEstablishmentAccessDetector(mongo, consultations, alerts,
                MacertTestSupport.properties(secret), clock, json);
    }

    private OutOfEstablishmentAccessDetector detector(MutableClock clock) {
        return detector(clock, "secret");
    }

    private int scanAt(Instant at) {
        return detector(new MutableClock(at)).scan();
    }

    private static Instant minutesAgo(int minutes) {
        return NOW.minus(Duration.ofMinutes(minutes));
    }

    private void seen(String patient, String site, String status) {
        Consultation.Organization organization = site == null ? null : new Consultation.Organization(site, site, "hospital");
        consultations.insert(new Consultation(null, patient, status, "AMB", null, null, minutesAgo(600), null, null,
                organization, List.of(), List.of(), List.of(), List.of(), null, List.of()));
    }

    private void followedElsewhere(String patient) {
        seen(patient, ELSEWHERE, "finished");
    }

    private AuditEvent event(String uid, String role, String patient, Instant at, String site) {
        return new AuditEvent("aud-%04d".formatted(++seq), "R", at, "0",
                new AuditEvent.Agent("human", uid, null, role, "RSS", site),
                new AuditEvent.EntityRef("Patient", patient, patient), "patient.read", "patient_read");
    }

    private AuditEvent read(String uid, String patient, Instant at, String site) {
        return audits.insert(event(uid, "RECEPTIONNISTE", patient, at, site));
    }

    private AuditEvent read(String patient, Instant at) {
        return read(DESK, patient, at, HERE);
    }

    private JsonNode onlyPayload() throws Exception {
        assertThat(alerts.findAll()).hasSize(1);
        return json.readTree(alerts.findAll().get(0).payload());
    }

    private static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(node -> values.add(node.asText()));
        return values;
    }

    @Test
    void aPatientFollowedOnlyElsewhereQueuesOneAlert() throws Exception {
        followedElsewhere("pat-1");
        AuditEvent access = read("pat-1", minutesAgo(25));

        assertThat(scanAt(NOW)).isEqualTo(1);

        MacertAlert alert = alerts.findAll().get(0);
        assertThat(alert.status()).isEqualTo(MacertAlert.Status.PENDING);
        assertThat(alert.type()).isEqualTo("ACCES_HORS_ETABLISSEMENT");
        assertThat(alert.rule()).isEqualTo("HORS_ETAB");
        assertThat(alert.compteUid()).isEqualTo(DESK);
        assertThat(alert.id()).isEqualTo("mdp-ACCES_HORS_ETABLISSEMENT-" + DESK + "-" + NOW.getEpochSecond());
        JsonNode body = onlyPayload();
        assertThat(body.get("source").asText()).isEqualTo("ms-mdp-clinique");
        assertThat(body.get("type").asText()).isEqualTo("ACCES_HORS_ETABLISSEMENT");
        assertThat(body.get("gravite_estimee").asText()).isEqualTo("MOYEN");
        assertThat(body.get("date_detection").asText()).isEqualTo("2026-06-10T12:00:00Z");
        assertThat(body.get("compte_uid").asText()).isEqualTo(DESK);
        assertThat(body.get("etablissement_id").asText()).isEqualTo(HERE);
        assertThat(body.get("cible").asText()).isEqualTo("COMPTE");
        assertThat(body.get("description").asText()).contains(HERE).contains(": 1,");
        assertThat(texts(body.get("references"))).containsExactly(access.id());
        // Neither the patient nor where they are followed.
        assertThat(alert.payload()).doesNotContain("pat-").doesNotContain(ELSEWHERE);
    }

    @Test
    void aTransferredPatientAlsoSeenHereIsNotReported() {
        followedElsewhere("pat-1");
        seen("pat-1", HERE, "finished");
        read("pat-1", minutesAgo(25));

        assertThat(scanAt(NOW)).isZero();
    }

    @Test
    void aPatientWithoutAnyConsultationIsNotReported() {
        read("pat-new", minutesAgo(25));

        assertThat(scanAt(NOW)).isZero();
    }

    @Test
    void aConsultationRegisteredAfterTheLookupClearsIt() {
        followedElsewhere("pat-1");
        read("pat-1", minutesAgo(25));
        seen("pat-1", HERE, "planned");

        assertThat(scanAt(NOW)).isZero();
    }

    @Test
    void otherRolesAreNeverReported() {
        followedElsewhere("pat-1");
        audits.insert(event("uid-doc", "MEDECIN", "pat-1", minutesAgo(25), HERE));
        audits.insert(event("uid-pat", "PATIENT", "pat-1", minutesAgo(25), HERE));
        audits.insert(event("uid-pharm", "PHARMACIEN", "pat-1", minutesAgo(25), HERE));

        assertThat(scanAt(NOW)).isZero();
    }

    @Test
    void refusedReadsWritesAndReadsWithoutAnEstablishmentDoNotCount() {
        followedElsewhere("pat-1");
        AuditEvent ok = event(DESK, "RECEPTIONNISTE", "pat-1", minutesAgo(25), HERE);
        audits.insert(new AuditEvent("aud-refused", "R", ok.recorded(), "4", ok.agent(), ok.entity(), null, null));
        audits.insert(new AuditEvent("aud-write", "C", ok.recorded(), "0", ok.agent(), ok.entity(), null, null));
        read("uid-desk-2", "pat-1", minutesAgo(25), null);
        read("uid-desk-3", "pat-1", minutesAgo(25), "");

        assertThat(scanAt(NOW)).isZero();
    }

    @Test
    void cancelledConsultationsDoNotCount() {
        seen("pat-only-cancelled", ELSEWHERE, "cancelled");
        read("uid-desk-2", "pat-only-cancelled", minutesAgo(25), HERE);
        followedElsewhere("pat-cancelled-here");
        seen("pat-cancelled-here", HERE, "cancelled");
        read("pat-cancelled-here", minutesAgo(25));

        assertThat(scanAt(NOW)).isEqualTo(1);
        assertThat(alerts.findAll().get(0).compteUid()).isEqualTo(DESK);
    }

    @Test
    void aConsultationWithoutAnEstablishmentSaysNothingEitherWay() {
        seen("pat-unlocated", null, "finished");
        read("uid-desk-2", "pat-unlocated", minutesAgo(25), HERE);
        seen("pat-both", null, "finished");
        followedElsewhere("pat-both");
        read("pat-both", minutesAgo(25));

        assertThat(scanAt(NOW)).isEqualTo(1);
        assertThat(alerts.findAll().get(0).compteUid()).isEqualTo(DESK);
    }

    @Test
    void nothingIsQueuedUntilTheFirstReadIsTwentyMinutesOld() {
        followedElsewhere("pat-1");
        read("pat-1", minutesAgo(19));

        assertThat(scanAt(NOW)).isZero();
        assertThat(scanAt(NOW.plus(Duration.ofMinutes(1)))).isEqualTo(1);
    }

    @Test
    void aBurstScannedEveryMinuteGivesOneGraveAlert() throws Exception {
        IntStream.range(0, 5).forEach(i -> {
            followedElsewhere("pat-" + i);
            read("pat-" + i, NOW.plus(Duration.ofMinutes(i)));
        });
        MutableClock clock = new MutableClock(NOW);
        int queued = 0;
        for (int minute = 0; minute <= 40; minute++) {
            queued += detector(clock).scan();
            clock.advance(Duration.ofMinutes(1));
        }

        assertThat(queued).isEqualTo(1);
        JsonNode body = onlyPayload();
        assertThat(body.get("gravite_estimee").asText()).isEqualTo("GRAVE");
        assertThat(body.get("references")).hasSize(5);
    }

    @Test
    void fourPatientsAreStillMoyenAndOnePatientReadAgainCountsOnce() throws Exception {
        IntStream.range(0, 4).forEach(i -> {
            followedElsewhere("pat-" + i);
            read("pat-" + i, minutesAgo(25));
        });
        read("pat-0", minutesAgo(24));
        read("pat-0", minutesAgo(23));

        assertThat(scanAt(NOW)).isEqualTo(1);
        JsonNode body = onlyPayload();
        assertThat(body.get("gravite_estimee").asText()).isEqualTo("MOYEN");
        assertThat(body.get("description").asText()).contains(": 4,");
    }

    @Test
    void aReadIsReportedOnceEvenWhenTheCooldownEnds() {
        followedElsewhere("pat-1");
        followedElsewhere("pat-2");
        read("pat-1", minutesAgo(20));
        read("pat-2", minutesAgo(10));

        assertThat(scanAt(NOW)).isEqualTo(1);
        for (int minute = 59; minute <= 200; minute++) {
            assertThat(scanAt(NOW.plus(Duration.ofMinutes(minute)))).isZero();
        }
    }

    @Test
    void whatIsReadAfterAnAlertGoesInTheNextOneAndNotBefore() throws Exception {
        followedElsewhere("pat-1");
        followedElsewhere("pat-2");
        followedElsewhere("pat-3");
        read("pat-1", minutesAgo(25));
        // Too recent to be judged, then one made during the cooldown.
        AuditEvent recent = read("pat-2", minutesAgo(9));
        assertThat(scanAt(NOW)).isEqualTo(1);
        assertThat(onlyPayload().get("references")).hasSize(1);
        AuditEvent later = read("pat-3", NOW.plus(Duration.ofMinutes(30)));

        assertThat(scanAt(NOW.plus(Duration.ofMinutes(59)))).isZero();
        assertThat(scanAt(NOW.plus(Duration.ofMinutes(62)))).isEqualTo(1);

        MacertAlert second = alerts.findFirstByCompteUidAndTypeOrderByCreatedAtDesc(DESK,
                "ACCES_HORS_ETABLISSEMENT").orElseThrow();
        assertThat(texts(json.readTree(second.payload()).get("references")))
                .containsExactly(recent.id(), later.id());
    }

    @Test
    void theTwoAlertTypesDoNotSuppressEachOther() {
        IntStream.range(0, 50).forEach(i -> {
            followedElsewhere("pat-" + i);
            read("pat-" + i, minutesAgo(25));
        });
        AbnormalAccessDetector abnormal = new AbnormalAccessDetector(mongo, alerts,
                MacertTestSupport.properties("secret"), new MutableClock(NOW), json);

        assertThat(abnormal.scan()).isEqualTo(1);
        assertThat(scanAt(NOW)).isEqualTo(1);

        alerts.deleteAll();
        assertThat(scanAt(NOW)).isEqualTo(1);
        assertThat(abnormal.scan()).isEqualTo(1);
        assertThat(alerts.findAll()).extracting(MacertAlert::type)
                .containsExactlyInAnyOrder("ACCES_ANORMAL", "ACCES_HORS_ETABLISSEMENT");
    }

    @Test
    void eachAccountGetsItsOwnAlert() {
        followedElsewhere("pat-1");
        read("uid-desk-1", "pat-1", minutesAgo(25), HERE);
        read("uid-desk-2", "pat-1", minutesAgo(25), HERE);
        read("uid-desk-3", "pat-1", minutesAgo(25), ELSEWHERE);

        assertThat(scanAt(NOW)).isEqualTo(2);
        assertThat(alerts.findAll()).extracting(MacertAlert::compteUid)
                .containsExactlyInAnyOrder("uid-desk-1", "uid-desk-2");
    }

    @Test
    void theEstablishmentIsSentOnlyWhenTheReadsAgreeOnOne() throws Exception {
        seen("pat-1", "CHU-TNG-01", "finished");
        read(DESK, "pat-1", minutesAgo(25), HERE);
        read(DESK, "pat-1", minutesAgo(24), ELSEWHERE);

        assertThat(scanAt(NOW)).isEqualTo(1);
        JsonNode body = onlyPayload();
        assertThat(body.has("etablissement_id")).isFalse();
        assertThat(body.get("description").asText()).contains(ELSEWHERE + ", " + HERE);
    }

    @Test
    void atMostTwentyReferencesAreSent() throws Exception {
        IntStream.range(0, 30).forEach(i -> {
            followedElsewhere("pat-" + i);
            read("pat-" + i, minutesAgo(25));
        });

        assertThat(scanAt(NOW)).isEqualTo(1);
        assertThat(onlyPayload().get("references")).hasSize(20);
    }

    @Test
    void nothingRunsWithoutTheClientSecret() {
        followedElsewhere("pat-1");
        read("pat-1", minutesAgo(25));

        assertThat(detector(new MutableClock(NOW), "").scan()).isZero();
        assertThat(alerts.findAll()).isEmpty();
    }
}
