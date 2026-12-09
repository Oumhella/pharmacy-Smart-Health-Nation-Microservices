package com.g4.mscertificationdmia.service;

import com.g4.mscertificationdmia.domain.CertificationDossier;
import com.g4.mscertificationdmia.domain.ComplementRequest;
import com.g4.mscertificationdmia.domain.Decision;
import com.g4.mscertificationdmia.domain.DecisionKind;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.domain.DossierType;
import com.g4.mscertificationdmia.domain.EvaluationStatus;
import com.g4.mscertificationdmia.domain.OutboxStatus;
import com.g4.mscertificationdmia.domain.RegistryStatus;
import com.g4.mscertificationdmia.domain.SuspensionCase;
import com.g4.mscertificationdmia.domain.SuspensionStatus;
import com.g4.mscertificationdmia.persistence.ComplementRequestRepository;
import com.g4.mscertificationdmia.persistence.DecisionRepository;
import com.g4.mscertificationdmia.persistence.DossierRepository;
import com.g4.mscertificationdmia.persistence.EvaluationRepository;
import com.g4.mscertificationdmia.persistence.RegistryEntryRepository;
import com.g4.mscertificationdmia.persistence.S3DecisionOutboxRepository;
import com.g4.mscertificationdmia.persistence.SuspensionCaseRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Business indicators (spec 11.1, GET /indicators) and the supervision envelope collected by the Health Data Hub
 * (GET /stats, source "certification"). Aggregates only: no uid, no dossier id, no patient data.
 */
@Service
public class IndicatorService {

    /** Categories of "dossiers_par_statut", in the order agreed with the Hub (supervision-s2-certification.md). */
    static final List<DossierStatus> STATS_CATEGORIES = List.of(DossierStatus.DRAFT, DossierStatus.SUBMITTED,
            DossierStatus.UNDER_REVIEW, DossierStatus.COMPLEMENT_REQUESTED, DossierStatus.IN_EVALUATION,
            DossierStatus.EVALUATED, DossierStatus.CERTIFIED, DossierStatus.REJECTED);

    private static final double SECONDS_PER_DAY = 86_400d;

    private final DossierRepository dossiers;
    private final DecisionRepository decisions;
    private final ComplementRequestRepository complements;
    private final RegistryEntryRepository registry;
    private final SuspensionCaseRepository cases;
    private final EvaluationRepository evaluations;
    private final S3DecisionOutboxRepository outbox;
    private final Clock clock;

    public IndicatorService(DossierRepository dossiers, DecisionRepository decisions,
                            ComplementRequestRepository complements, RegistryEntryRepository registry,
                            SuspensionCaseRepository cases, EvaluationRepository evaluations,
                            S3DecisionOutboxRepository outbox, Clock clock) {
        this.dossiers = dossiers;
        this.decisions = decisions;
        this.complements = complements;
        this.registry = registry;
        this.cases = cases;
        this.evaluations = evaluations;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> indicators() {
        Map<String, Object> m = new LinkedHashMap<>();
        Processing p = processing();
        m.put("averageProcessingDays", p.averageDays());
        m.put("averageProcessingDaysExcludingComplements", p.averageDaysExcludingComplements());
        m.put("decidedDossiers", p.count());
        m.put("dossiersByStatus", byStatus());
        m.put("certifiedCount", registry.countByStatus(RegistryStatus.CERTIFIED));
        m.put("suspendedCount", registry.countByStatus(RegistryStatus.SUSPENDED));
        m.put("publicSectorCertifiedCount", registry.countByStatusAndPublicSectorTrue(RegistryStatus.CERTIFIED));
        m.put("suspensionCases", suspensionIndicators());
        m.put("evaluations", Map.of(
                "running", evaluations.countByStatus(EvaluationStatus.RUNNING),
                "failed", evaluations.countByStatus(EvaluationStatus.FAILED)));
        m.put("s3Deliveries", Map.of(
                "pending", outbox.countByStatus(OutboxStatus.EN_ATTENTE),
                "failed", outbox.countByStatus(OutboxStatus.ECHEC)));
        m.put("asOf", Instant.now(clock).toString());
        return m;
    }

    /** Envelope of SUPERVISION-STATS-API.md / g4-ms-certification-dm-ia-stats.json. Elements that cannot be computed are omitted. */
    @Transactional(readOnly = true)
    public Map<String, Object> supervisionStats() {
        List<Map<String, Object>> elements = new ArrayList<>();
        elements.add(kpi("ia_certifiees_total", "IA médicales certifiées",
                registry.countByStatus(RegistryStatus.CERTIFIED), "nombre"));
        elements.add(kpi("ia_suspendues_total", "IA médicales suspendues",
                registry.countByStatus(RegistryStatus.SUSPENDED), "nombre"));
        Double average = processing().averageDays();
        if (average != null) {
            elements.add(kpi("delai_moyen_instruction_jours", "Délai moyen d'instruction (jours)", average, "jours"));
        }
        Map<String, Long> counts = byStatus();
        Map<String, Object> bars = new LinkedHashMap<>();
        bars.put("categories", STATS_CATEGORIES.stream().map(Enum::name).toList());
        bars.put("valeurs", STATS_CATEGORIES.stream().map(s -> counts.getOrDefault(s.name(), 0L)).toList());
        elements.add(element("dossiers_par_statut", "Dossiers de certification par statut", "barres", bars));
        elements.add(kpi("cas_suspension_ouverts", "Cas de suspension ouverts (M2)",
                cases.countByStatus(SuspensionStatus.OPEN), "nombre"));

        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("source", "certification");
        envelope.put("genere_le", Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString());
        envelope.put("elements", elements);
        return envelope;
    }

    // ---------------------------------------------------------------- computations

    record Processing(Double averageDays, Double averageDaysExcludingComplements, int count) {}

    /** INITIAL dossiers decided CERTIFIED or REJECTED: days from submission to the committee decision. */
    private Processing processing() {
        List<CertificationDossier> decided = dossiers.findByTypeAndStatusIn(DossierType.INITIAL,
                List.of(DossierStatus.CERTIFIED, DossierStatus.REJECTED));
        if (decided.isEmpty()) return new Processing(null, null, 0);
        Map<UUID, Instant> decidedAt = decisions.findByKind(DecisionKind.CERTIFICATION).stream()
                .filter(d -> d.getDossierId() != null)
                .collect(Collectors.toMap(Decision::getDossierId, Decision::getDecidedAt, (a, b) -> a.isBefore(b) ? a : b));
        Map<UUID, List<ComplementRequest>> waits = complements.findByDossierIdIn(
                decided.stream().map(CertificationDossier::getId).toList()).stream()
                .collect(Collectors.groupingBy(ComplementRequest::getDossierId));

        List<Double> total = new ArrayList<>(), excluding = new ArrayList<>();
        for (CertificationDossier d : decided) {
            Instant end = decidedAt.get(d.getId());
            if (d.getSubmittedAt() == null || end == null) continue;
            double days = Duration.between(d.getSubmittedAt(), end).toSeconds() / SECONDS_PER_DAY;
            double waiting = waits.getOrDefault(d.getId(), List.of()).stream()
                    .filter(c -> c.getAnsweredAt() != null)
                    .mapToDouble(c -> Duration.between(c.getRequestedAt(), c.getAnsweredAt()).toSeconds() / SECONDS_PER_DAY)
                    .sum();
            total.add(days);
            excluding.add(Math.max(0, days - waiting));
        }
        return new Processing(avg(total), avg(excluding), total.size());
    }

    private Map<String, Long> byStatus() {
        Map<DossierStatus, Long> counts = new EnumMap<>(DossierStatus.class);
        for (Object[] row : dossiers.countByStatus()) counts.put((DossierStatus) row[0], (Long) row[1]);
        Map<String, Long> out = new LinkedHashMap<>();
        for (DossierStatus s : DossierStatus.values()) out.put(s.name(), counts.getOrDefault(s, 0L));
        return out;
    }

    /** Group's target: serious incidents re-evaluated within 30 days (spec 11.1). */
    private Map<String, Object> suspensionIndicators() {
        List<SuspensionCase> resolved = cases.findByStatusNot(SuspensionStatus.OPEN).stream()
                .filter(c -> !c.isAlreadySuspended() && c.getResolvedAt() != null).toList();
        List<Double> days = resolved.stream()
                .map(c -> Duration.between(c.getReceivedAt(), c.getResolvedAt()).toSeconds() / SECONDS_PER_DAY)
                .sorted(Comparator.naturalOrder()).toList();
        Map<String, Object> m = new HashMap<>();
        m.put("open", cases.countByStatus(SuspensionStatus.OPEN));
        m.put("resolved", resolved.size());
        m.put("resolvedWithin30Days", days.stream().filter(d -> d <= 30).count());
        Double average = avg(days);
        if (average != null) m.put("averageReviewDays", average);
        return m;
    }

    private static Double avg(List<Double> values) {
        OptionalDouble a = values.stream().mapToDouble(Double::doubleValue).average();
        return a.isPresent() ? Math.round(a.getAsDouble() * 10d) / 10d : null;
    }

    private static Map<String, Object> kpi(String code, String label, Number value, String unit) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("valeur", value);
        data.put("unite", unit);
        return element(code, label, "kpi", data);
    }

    private static Map<String, Object> element(String code, String label, String display, Map<String, Object> data) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("code", code);
        e.put("libelle", label);
        e.put("affichage", display);
        e.put("donnees", data);
        return e;
    }
}
