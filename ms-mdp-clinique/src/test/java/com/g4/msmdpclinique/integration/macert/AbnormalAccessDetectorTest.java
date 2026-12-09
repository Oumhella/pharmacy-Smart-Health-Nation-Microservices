package com.g4.msmdpclinique.integration.macert;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.AbstractMongoIntegrationTest;
import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.integration.macert.MacertTestSupport.MutableClock;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** The two rules of S3 doc §11.4 against a real MongoDB, with a clock the test controls. */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
class AbnormalAccessDetectorTest extends AbstractMongoIntegrationTest {

    /** 13:00 in Casablanca (UTC+1 in June): outside the night window. */
    private static final Instant DAYTIME = Instant.parse("2026-06-10T12:00:00Z");
    /** 03:30 in Casablanca: inside the night window. */
    private static final Instant NIGHT = Instant.parse("2026-06-10T02:30:00Z");

    @Autowired MongoTemplate mongo;
    @Autowired AuditEventRepository audits;
    @Autowired MacertAlertRepository alerts;
    @Autowired ObjectMapper json;

    private int seq;

    @BeforeEach
    void reset() {
        audits.deleteAll();
        alerts.deleteAll();
        seq = 0;
    }

    private AbnormalAccessDetector detector(MutableClock clock, String secret) {
        return new AbnormalAccessDetector(mongo, alerts, MacertTestSupport.properties(secret), clock, json);
    }

    private AbnormalAccessDetector detector(MutableClock clock) {
        return detector(clock, "secret");
    }

    private AuditEvent read(String uid, String patient, Instant at, String outcome, String site) {
        return new AuditEvent("aud-%04d".formatted(++seq), "R", at, outcome,
                new AuditEvent.Agent("human", uid, "INPE-" + uid, "doctor", "RSS", site),
                new AuditEvent.EntityRef("Patient", patient, patient), "dossier.read", null);
    }

    private void readDistinct(String uid, int count, Instant at) {
        IntStream.range(0, count).forEach(i -> audits.insert(read(uid, "pat-" + uid + "-" + i, at, "0", "CHU-RAB-01")));
    }

    @Test
    void fiftyDistinctPatientsInTheHourQueueOneAlert() throws Exception {
        readDistinct("uid-doc-1", 50, DAYTIME.minus(Duration.ofMinutes(10)));

        assertThat(detector(new MutableClock(DAYTIME)).scan()).isEqualTo(1);

        List<MacertAlert> queued = alerts.findAll();
        assertThat(queued).hasSize(1);
        MacertAlert alert = queued.get(0);
        assertThat(alert.status()).isEqualTo(MacertAlert.Status.PENDING);
        assertThat(alert.rule()).isEqualTo("DAY");
        assertThat(alert.compteUid()).isEqualTo("uid-doc-1");
        assertThat(alert.id()).isEqualTo("mdp-ACCES_ANORMAL-uid-doc-1-" + DAYTIME.getEpochSecond());

        JsonNode body = json.readTree(alert.payload());
        Set<String> keys = new TreeSet<>();
        body.fieldNames().forEachRemaining(keys::add);
        assertThat(keys).containsExactlyInAnyOrder("source", "type", "gravite_estimee", "date_detection",
                "compte_uid", "etablissement_id", "cible", "description", "references");
        assertThat(body.get("source").asText()).isEqualTo("ms-mdp-clinique");
        assertThat(body.get("type").asText()).isEqualTo("ACCES_ANORMAL");
        assertThat(body.get("gravite_estimee").asText()).isEqualTo("GRAVE");
        assertThat(body.get("date_detection").asText()).isEqualTo("2026-06-10T12:00:00Z");
        assertThat(body.get("compte_uid").asText()).isEqualTo("uid-doc-1");
        assertThat(body.get("etablissement_id").asText()).isEqualTo("CHU-RAB-01");
        assertThat(body.get("cible").asText()).isEqualTo("COMPTE");
        assertThat(body.get("description").asText()).contains("50").contains("1 h");
        assertThat(body.get("description").asText().length()).isLessThanOrEqualTo(1000);
        // Evidence is audit-event ids, at most 20, and nothing that names a patient.
        List<String> references = new ArrayList<>();
        body.get("references").forEach(n -> references.add(n.asText()));
        assertThat(references).hasSize(20).allMatch(r -> r.startsWith("aud-"));
        assertThat(alert.payload()).doesNotContain("pat-");
    }

    @Test
    void theSamePatientReadFiftyTimesIsNotAbnormal() {
        IntStream.range(0, 50).forEach(i ->
                audits.insert(read("uid-doc-1", "pat-1", DAYTIME.minus(Duration.ofMinutes(5)), "0", "CHU-RAB-01")));

        assertThat(detector(new MutableClock(DAYTIME)).scan()).isZero();
        assertThat(alerts.count()).isZero();
    }

    @Test
    void fortyNineDistinctPatientsAreBelowTheThreshold() {
        readDistinct("uid-doc-1", 49, DAYTIME.minus(Duration.ofMinutes(10)));

        assertThat(detector(new MutableClock(DAYTIME)).scan()).isZero();
    }

    @Test
    void readsOlderThanTheWindowDoNotCount() {
        readDistinct("uid-doc-1", 50, DAYTIME.minus(Duration.ofMinutes(61)));

        assertThat(detector(new MutableClock(DAYTIME)).scan()).isZero();
    }

    @Test
    void onlySuccessfulDossierReadsByPeopleCount() {
        Instant at = DAYTIME.minus(Duration.ofMinutes(10));
        // Refused reads.
        IntStream.range(0, 60).forEach(i -> audits.insert(read("uid-refused", "pat-r" + i, at, "4", "CHU-RAB-01")));
        // The forensic search of the log: no patient on the entity.
        IntStream.range(0, 60).forEach(i -> audits.insert(new AuditEvent("aud-f%04d".formatted(i), "R", at, "0",
                new AuditEvent.Agent("human", "uid-forensic", null, "security", null, null),
                new AuditEvent.EntityRef("Agent", "x", null), "forensic", null)));
        // Writes.
        IntStream.range(0, 60).forEach(i -> audits.insert(new AuditEvent("aud-w%04d".formatted(i), "C", at, "0",
                new AuditEvent.Agent("human", "uid-writer", null, "doctor", null, null),
                new AuditEvent.EntityRef("Consultation", "c" + i, "pat-w" + i), "consultation.create", null)));
        // Machines.
        IntStream.range(0, 60).forEach(i -> audits.insert(new AuditEvent("aud-m%04d".formatted(i), "R", at, "0",
                new AuditEvent.Agent("system", "groupe-b", null, null, null, null),
                new AuditEvent.EntityRef("Patient", "pat-m" + i, "pat-m" + i), "dossier.read", null)));

        assertThat(detector(new MutableClock(DAYTIME)).scan()).isZero();
        assertThat(alerts.count()).isZero();
    }

    @Test
    void eachOffendingAccountGetsItsOwnAlertAndOthersNone() {
        Instant at = DAYTIME.minus(Duration.ofMinutes(10));
        readDistinct("uid-a", 55, at);
        readDistinct("uid-b", 50, at);
        readDistinct("uid-c", 10, at);

        assertThat(detector(new MutableClock(DAYTIME)).scan()).isEqualTo(2);
        assertThat(alerts.findAll()).extracting(MacertAlert::compteUid).containsExactlyInAnyOrder("uid-a", "uid-b");
    }

    @Test
    void aSecondScanWithinTheCooldownAddsNothingButAnotherHourDoes() {
        MutableClock clock = new MutableClock(DAYTIME);
        AbnormalAccessDetector detector = detector(clock);
        readDistinct("uid-doc-1", 50, DAYTIME.minus(Duration.ofMinutes(10)));

        assertThat(detector.scan()).isEqualTo(1);
        clock.advance(Duration.ofMinutes(5));
        assertThat(detector.scan()).isZero();
        assertThat(alerts.count()).isEqualTo(1);

        // Past the cooldown, with fresh reads in the new hour: a new alert with a new key.
        clock.advance(Duration.ofMinutes(60));
        IntStream.range(100, 150).forEach(i ->
                audits.insert(read("uid-doc-1", "pat-new-" + i, clock.instant().minus(Duration.ofMinutes(2)), "0", "CHU-RAB-01")));
        assertThat(detector.scan()).isEqualTo(1);
        assertThat(alerts.count()).isEqualTo(2);
    }

    @Test
    void tenDistinctPatientsAtNightQueueANightAlert() throws Exception {
        // 01:00 local, an hour and a half before the scan: outside the day window, inside the night window.
        readDistinct("uid-night", 10, Instant.parse("2026-06-10T00:00:00Z"));

        assertThat(detector(new MutableClock(NIGHT)).scan()).isEqualTo(1);

        MacertAlert alert = alerts.findAll().get(0);
        assertThat(alert.rule()).isEqualTo("NIGHT");
        JsonNode body = json.readTree(alert.payload());
        assertThat(body.get("description").asText()).contains("10").contains("00h00").contains("05h00");
    }

    @Test
    void nineAtNightIsStillBelowTheThreshold() {
        readDistinct("uid-night", 9, Instant.parse("2026-06-10T00:00:00Z"));

        assertThat(detector(new MutableClock(NIGHT)).scan()).isZero();
    }

    @Test
    void theNightRuleOnlyRunsDuringTheNight() {
        // 06:30 in Casablanca: the same ten reads, but the night is over and the hour is quiet.
        readDistinct("uid-night", 10, Instant.parse("2026-06-10T00:00:00Z"));

        assertThat(detector(new MutableClock(Instant.parse("2026-06-10T05:30:00Z"))).scan()).isZero();
    }

    @Test
    void readsBeforeLocalMidnightAreNotPartOfTheNight() {
        // 23:30 in Casablanca the evening before.
        readDistinct("uid-night", 10, Instant.parse("2026-06-09T22:30:00Z"));

        assertThat(detector(new MutableClock(NIGHT)).scan()).isZero();
    }

    @Test
    void theEstablishmentIsSentOnlyWhenTheReadsAgreeOnOne() throws Exception {
        Instant at = DAYTIME.minus(Duration.ofMinutes(10));
        IntStream.range(0, 50).forEach(i ->
                audits.insert(read("uid-doc-1", "pat-" + i, at, "0", i % 2 == 0 ? "CHU-RAB-01" : "CHU-FES-01")));

        assertThat(detector(new MutableClock(DAYTIME)).scan()).isEqualTo(1);

        JsonNode body = json.readTree(alerts.findAll().get(0).payload());
        assertThat(body.has("etablissement_id")).isFalse();
    }

    @Test
    void nothingRunsWithoutTheClientSecret() {
        readDistinct("uid-doc-1", 50, DAYTIME.minus(Duration.ofMinutes(10)));

        assertThat(detector(new MutableClock(DAYTIME), "").scan()).isZero();
        assertThat(alerts.count()).isZero();
    }

    @Test
    void theKeyIsSafeAndNeverLongerThan128Characters() {
        String key = AbnormalAccessDetector.idempotencyKey("a b/é" + "x".repeat(200), Instant.parse("2026-06-10T12:00:00Z"));

        assertThat(key).hasSizeLessThanOrEqualTo(128).matches("[A-Za-z0-9._-]+").startsWith("mdp-ACCES_ANORMAL-a_b__x")
                .endsWith("-" + Instant.parse("2026-06-10T12:00:00Z").getEpochSecond());
    }
}
