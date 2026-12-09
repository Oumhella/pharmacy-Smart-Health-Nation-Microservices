package com.g4.msmdpclinique.integration.macert;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.config.MacertProperties;
import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.repository.ConsultationRepository;
import com.g4.msmdpclinique.service.AuditEventService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Looks in the read log for a receptionist opening the dossier of a patient who is followed elsewhere and queues an
 * {@code ACCES_HORS_ETABLISSEMENT} alert for S3. A read counts when the patient has a non-cancelled consultation
 * naming an establishment, and none at the account's {@code etablissement_actif}. The read itself is never blocked.
 *
 * <p>Judged after the fact: a read waits {@code outOfEstablishmentSettle}, so that a consultation registered just
 * after the lookup clears it. The first one then waits {@code outOfEstablishmentCollect} more, so that one alert
 * counts the reads that follow it. At most one alert per account per {@code cooldown}, and a read is never
 * reported twice: the next alert starts where the previous one stopped.
 */
@Component
public class OutOfEstablishmentAccessDetector {

    private static final Logger log = LoggerFactory.getLogger(OutOfEstablishmentAccessDetector.class);
    private static final int MAX_REFERENCES = 20;
    private static final DateTimeFormatter MINUTE =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneOffset.UTC);

    static final String RULE = "HORS_ETAB";
    static final String ROLE = "RECEPTIONNISTE";
    static final String GRAVITY_DEFAULT = "MOYEN";
    static final String GRAVITY_MANY = "GRAVE";

    /** One patient seen from one establishment: the unit the consultations are asked about. */
    private record Visit(String patientId, String etablissement) {
    }

    private final MongoTemplate mongo;
    private final ConsultationRepository consultations;
    private final MacertAlertRepository alerts;
    private final MacertProperties properties;
    private final Clock clock;
    private final ObjectMapper mapper;

    public OutOfEstablishmentAccessDetector(MongoTemplate mongo, ConsultationRepository consultations,
            MacertAlertRepository alerts, MacertProperties properties, Clock clock, ObjectMapper mapper) {
        this.mongo = mongo;
        this.consultations = consultations;
        this.alerts = alerts;
        this.properties = properties;
        this.clock = clock;
        this.mapper = mapper;
    }

    @Scheduled(fixedDelayString = "${mdp.macert.scan-interval:PT60S}", initialDelayString = "PT40S")
    public void scheduledScan() {
        try {
            scan();
        } catch (RuntimeException e) {
            log.warn("out-of-establishment scan failed, will retry at the next tick", e);
        }
    }

    /** One pass; returns the number of alerts queued. */
    public int scan() {
        if (!properties.active()) {
            return 0;
        }
        Instant now = clock.instant();
        Instant settled = now.minus(properties.outOfEstablishmentSettle());
        Instant collected = settled.minus(properties.outOfEstablishmentCollect());
        Map<Visit, Boolean> verdicts = new HashMap<>();
        int queued = 0;
        // Twice the cooldown: what was read during one is still there when it ends.
        Map<String, List<AuditEvent>> byAccount = reads(settled.minus(properties.cooldown().multipliedBy(2)), settled)
                .stream()
                .filter(read -> read.agent().identity() != null && !read.agent().identity().isBlank())
                .collect(Collectors.groupingBy(read -> read.agent().identity(), LinkedHashMap::new,
                        Collectors.toList()));
        for (Map.Entry<String, List<AuditEvent>> account : byAccount.entrySet()) {
            String uid = account.getKey();
            Optional<MacertAlert> last = alerts.findFirstByCompteUidAndTypeOrderByCreatedAtDesc(uid,
                    AlertPayload.TYPE_OUT_OF_ESTABLISHMENT);
            if (last.isPresent() && last.get().createdAt().isAfter(now.minus(properties.cooldown()))) {
                continue;
            }
            Instant reported = last.map(a -> a.createdAt().minus(properties.outOfEstablishmentSettle()))
                    .orElse(Instant.MIN);
            List<AuditEvent> outside = account.getValue().stream()
                    .filter(read -> read.recorded().isAfter(reported))
                    .filter(read -> verdicts.computeIfAbsent(
                            new Visit(read.entity().patientId(), read.agent().etablissement()), this::isOutside))
                    .toList();
            // Oldest first: nothing is queued until the first of them has been held long enough.
            if (outside.isEmpty() || outside.get(0).recorded().isAfter(collected)) {
                continue;
            }
            if (queue(uid, outside, now)) {
                queued++;
            }
        }
        return queued;
    }

    /** Successful dossier reads by receptionists that name a patient and an establishment, oldest first. */
    private List<AuditEvent> reads(Instant after, Instant upTo) {
        Query query = new Query(Criteria.where("action").is(AuditEventService.ACTION_READ)
                .and("outcome").is(AuditEventService.OUTCOME_SUCCESS)
                .and("agent.type").is("human")
                .and("agent.role").is(ROLE)
                .and("agent.etablissement").nin(null, "")
                .and("entity.patient_id").ne(null)
                .and("recorded").gt(after).lte(upTo))
                .with(Sort.by("recorded", "_id"));
        return mongo.find(query, AuditEvent.class);
    }

    /** A consultation without an establishment says nothing either way. */
    private boolean isOutside(Visit visit) {
        return consultations.existsByPatientIdAndStatusNotAndOrganizationIdNotNull(visit.patientId(), "cancelled")
                && !consultations.existsByPatientIdAndStatusNotAndOrganizationId(visit.patientId(), "cancelled",
                        visit.etablissement());
    }

    private boolean queue(String uid, List<AuditEvent> outside, Instant now) {
        long patients = outside.stream().map(read -> read.entity().patientId()).distinct().count();
        List<String> sites = outside.stream().map(read -> read.agent().etablissement()).distinct().sorted().toList();
        Instant detected = now.truncatedTo(ChronoUnit.SECONDS);
        AlertPayload payload = new AlertPayload(
                properties.clientId(),
                AlertPayload.TYPE_OUT_OF_ESTABLISHMENT,
                patients >= properties.outOfEstablishmentGraveThreshold() ? GRAVITY_MANY : GRAVITY_DEFAULT,
                detected.toString(),
                uid,
                sites.size() == 1 ? sites.get(0) : null,
                AlertPayload.TARGET_ACCOUNT,
                description(patients, sites, outside),
                outside.stream().map(AuditEvent::id).limit(MAX_REFERENCES).toList());
        String json;
        try {
            json = mapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot serialise alert for " + uid, e);
        }
        try {
            alerts.insert(MacertAlert.pending(
                    MacertAlert.idempotencyKey(AlertPayload.TYPE_OUT_OF_ESTABLISHMENT, uid, detected), uid,
                    AlertPayload.TYPE_OUT_OF_ESTABLISHMENT, RULE, now, json));
            log.info("out-of-establishment access: account {} opened {} dossiers, alert queued", uid, patients);
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    /** No patient data, and nothing about where a patient is followed: counts, the reader's site and the times. */
    private static String description(long patients, List<String> sites, List<AuditEvent> outside) {
        String site = String.join(", ", sites);
        return ("Dossiers de patients jamais pris en charge à l'établissement actif du compte (%s) ouverts par un "
                + "compte de réception : %d, entre le %s et le %s (UTC).")
                .formatted(site, patients, MINUTE.format(outside.get(0).recorded()),
                        MINUTE.format(outside.get(outside.size() - 1).recorded()));
    }
}
