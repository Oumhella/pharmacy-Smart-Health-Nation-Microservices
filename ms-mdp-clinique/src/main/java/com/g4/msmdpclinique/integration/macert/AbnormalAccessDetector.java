package com.g4.msmdpclinique.integration.macert;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g4.msmdpclinique.config.MacertProperties;
import com.g4.msmdpclinique.service.AuditEventService;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Looks in the read log for one account opening an abnormal number of dossiers and queues an {@code ACCES_ANORMAL}
 * alert for S3 (S3 doc §11.4): at least {@code dayThreshold} distinct patients in the last {@code dayWindow}, or at
 * least {@code nightThreshold} between {@code nightStartHour} and {@code nightEndHour} local time. Only successful
 * dossier reads by people count; the same patient read again counts once. Runs on the scheduler, never on a
 * request thread, so reads are not slowed down.
 */
@Component
public class AbnormalAccessDetector {

    private static final Logger log = LoggerFactory.getLogger(AbnormalAccessDetector.class);
    private static final int MAX_REFERENCES = 20;

    static final String RULE_DAY = "DAY";
    static final String RULE_NIGHT = "NIGHT";

    private final MongoTemplate mongo;
    private final MacertAlertRepository alerts;
    private final MacertProperties properties;
    private final Clock clock;
    private final ObjectMapper mapper;

    public AbnormalAccessDetector(MongoTemplate mongo, MacertAlertRepository alerts, MacertProperties properties,
            Clock clock, ObjectMapper mapper) {
        this.mongo = mongo;
        this.alerts = alerts;
        this.properties = properties;
        this.clock = clock;
        this.mapper = mapper;
    }

    @Scheduled(fixedDelayString = "${mdp.macert.scan-interval:PT60S}", initialDelayString = "PT20S")
    public void scheduledScan() {
        try {
            scan();
        } catch (RuntimeException e) {
            log.warn("abnormal-access scan failed, will retry at the next tick", e);
        }
    }

    /** One pass over both rules; returns the number of alerts queued. */
    public int scan() {
        if (!properties.active()) {
            return 0;
        }
        Instant now = clock.instant();
        int queued = scanRule(RULE_DAY, now.minus(properties.dayWindow()), now, properties.dayThreshold());
        ZoneId zone = ZoneId.of(properties.nightZone());
        ZonedDateTime local = now.atZone(zone);
        if (local.getHour() >= properties.nightStartHour() && local.getHour() < properties.nightEndHour()) {
            Instant from = local.toLocalDate().atTime(properties.nightStartHour(), 0).atZone(zone).toInstant();
            queued += scanRule(RULE_NIGHT, from, now, properties.nightThreshold());
        }
        return queued;
    }

    private int scanRule(String rule, Instant from, Instant now, int threshold) {
        int queued = 0;
        for (Document row : offenders(from, now, threshold)) {
            String uid = row.getString("_id");
            if (uid == null || uid.isBlank()) {
                continue;
            }
            Instant recentlyAlerted = now.minus(properties.cooldown());
            if (alerts.existsByCompteUidAndTypeAndCreatedAtAfter(uid, AlertPayload.TYPE_ABNORMAL_ACCESS,
                    recentlyAlerted)) {
                continue;
            }
            if (queue(rule, uid, row, now, threshold)) {
                queued++;
            }
        }
        return queued;
    }

    /** One row per account over the threshold: {@code _id} uid, {@code count}, {@code sites}, {@code ids}. */
    private List<Document> offenders(Instant from, Instant to, int threshold) {
        List<Document> pipeline = List.of(
                new Document("$match", new Document("action", AuditEventService.ACTION_READ)
                        .append("outcome", AuditEventService.OUTCOME_SUCCESS)
                        .append("agent.type", "human")
                        .append("entity.patient_id", new Document("$type", "string"))
                        .append("recorded", new Document("$gte", Date.from(from)).append("$lte", Date.from(to)))),
                new Document("$group", new Document("_id", "$agent.identity")
                        .append("patients", new Document("$addToSet", "$entity.patient_id"))
                        .append("sites", new Document("$addToSet", "$agent.etablissement"))
                        .append("ids", new Document("$push", "$_id"))),
                new Document("$project", new Document("count", new Document("$size", "$patients"))
                        .append("sites", 1)
                        .append("ids", new Document("$slice", List.of("$ids", MAX_REFERENCES)))),
                new Document("$match", new Document("count", new Document("$gte", threshold))));
        return mongo.getCollection("audit_events").aggregate(pipeline).into(new ArrayList<>());
    }

    private boolean queue(String rule, String uid, Document row, Instant now, int threshold) {
        int count = row.getInteger("count", 0);
        List<String> sites = row.getList("sites", String.class, List.of()).stream()
                .filter(s -> s != null && !s.isBlank()).toList();
        List<String> references = row.getList("ids", Object.class, List.of()).stream()
                .map(String::valueOf).toList();
        Instant detected = now.truncatedTo(ChronoUnit.SECONDS);
        AlertPayload payload = new AlertPayload(
                properties.clientId(),
                AlertPayload.TYPE_ABNORMAL_ACCESS,
                properties.gravite(),
                detected.toString(),
                uid,
                sites.size() == 1 ? sites.get(0) : null,
                AlertPayload.TARGET_ACCOUNT,
                description(rule, count, threshold),
                references.isEmpty() ? null : references);
        String json;
        try {
            json = mapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("cannot serialise alert for " + uid, e);
        }
        try {
            alerts.insert(MacertAlert.pending(idempotencyKey(uid, detected), uid,
                    AlertPayload.TYPE_ABNORMAL_ACCESS, rule, now, json));
            log.info("abnormal access: account {} opened {} distinct dossiers ({}), alert queued", uid, count, rule);
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    /** No patient data: only counts, thresholds and the window. */
    private String description(String rule, int count, int threshold) {
        if (RULE_NIGHT.equals(rule)) {
            return "%d dossiers patients distincts consultés par le même compte entre %02dh00 et %02dh00 (heure locale), seuil %d."
                    .formatted(count, properties.nightStartHour(), properties.nightEndHour(), threshold);
        }
        return "%d dossiers patients distincts consultés par le même compte en %s, seuil %d."
                .formatted(count, window(properties.dayWindow()), threshold);
    }

    private static String window(Duration d) {
        long minutes = d.toMinutes();
        return minutes % 60 == 0 ? (minutes / 60) + " h" : minutes + " min";
    }

    static String idempotencyKey(String uid, Instant detected) {
        return MacertAlert.idempotencyKey(AlertPayload.TYPE_ABNORMAL_ACCESS, uid, detected);
    }
}
