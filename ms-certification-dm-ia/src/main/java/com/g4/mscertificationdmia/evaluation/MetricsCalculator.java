package com.g4.mscertificationdmia.evaluation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Binary-classification metrics for the automated evaluation (spec 4.2): performance (accuracy, sensitivity,
 * specificity, F1), bias (performance gap between subgroups) and robustness (drop on perturbed inputs).
 * Labels are compared case-insensitively; "positive", "1", "true" and "yes" are the positive class.
 */
public final class MetricsCalculator {

    private static final Set<String> POSITIVE = Set.of("positive", "1", "true", "yes", "pos");

    private MetricsCalculator() {}

    /** One record of the test set with the model's prediction. */
    public record Outcome(String expected, String predicted, Map<String, Object> attributes) {}

    public record Confusion(long tp, long fp, long tn, long fn) {
        long total() { return tp + fp + tn + fn; }
        Double accuracy() { return ratio(tp + tn, total()); }
        Double sensitivity() { return ratio(tp, tp + fn); }
        Double specificity() { return ratio(tn, tn + fp); }
        Double precision() { return ratio(tp, tp + fp); }
        Double f1() {
            Double p = precision(), r = sensitivity();
            if (p == null || r == null || p + r == 0) return null;
            return round(2 * p * r / (p + r));
        }
    }

    public static boolean isPositive(String label) {
        return label != null && POSITIVE.contains(label.trim().toLowerCase(Locale.ROOT));
    }

    public static Confusion confusion(Collection<Outcome> outcomes) {
        long tp = 0, fp = 0, tn = 0, fn = 0;
        for (Outcome o : outcomes) {
            boolean expected = isPositive(o.expected());
            boolean predicted = isPositive(o.predicted());
            if (expected && predicted) tp++;
            else if (!expected && predicted) fp++;
            else if (!expected) tn++;
            else fn++;
        }
        return new Confusion(tp, fp, tn, fn);
    }

    /** {accuracy, sensitivity, specificity, f1, records}. Undefined ratios (no positives, ...) are omitted. */
    public static Map<String, Object> performance(Collection<Outcome> outcomes) {
        Confusion c = confusion(outcomes);
        Map<String, Object> m = new LinkedHashMap<>();
        putIfPresent(m, "accuracy", c.accuracy());
        putIfPresent(m, "sensitivity", c.sensitivity());
        putIfPresent(m, "specificity", c.specificity());
        putIfPresent(m, "f1", c.f1());
        m.put("records", c.total());
        return m;
    }

    /**
     * For each subgroup attribute, sensitivity and accuracy per group value and the largest sensitivity gap.
     * The attribute with the largest gap is reported first, in the same shape as a manual entry:
     * {attribute, groups, maxGap, byAttribute}.
     */
    public static Map<String, Object> bias(Collection<Outcome> outcomes, List<String> subgroupAttributes) {
        Map<String, Object> byAttribute = new LinkedHashMap<>();
        String worstAttribute = null;
        double worstGap = -1;
        Map<String, Object> worstGroups = Map.of();

        for (String attribute : subgroupAttributes == null ? List.<String>of() : subgroupAttributes) {
            Map<String, List<Outcome>> groups = new TreeMap<>();
            for (Outcome o : outcomes) {
                Object value = o.attributes() == null ? null : o.attributes().get(attribute);
                if (value == null || value.toString().isBlank()) continue;
                groups.computeIfAbsent(value.toString(), k -> new ArrayList<>()).add(o);
            }
            if (groups.isEmpty()) continue;

            Map<String, Object> groupMetrics = new LinkedHashMap<>();
            List<Double> sensitivities = new ArrayList<>();
            groups.forEach((value, list) -> {
                Confusion c = confusion(list);
                Map<String, Object> gm = new LinkedHashMap<>();
                putIfPresent(gm, "sensitivity", c.sensitivity());
                putIfPresent(gm, "accuracy", c.accuracy());
                gm.put("records", c.total());
                groupMetrics.put(value, gm);
                if (c.sensitivity() != null) sensitivities.add(c.sensitivity());
            });
            double gap = sensitivities.size() < 2 ? 0.0
                    : round(sensitivities.stream().mapToDouble(Double::doubleValue).max().orElse(0)
                    - sensitivities.stream().mapToDouble(Double::doubleValue).min().orElse(0));

            Map<String, Object> attr = new LinkedHashMap<>();
            attr.put("groups", groupMetrics);
            attr.put("maxGap", gap);
            byAttribute.put(attribute, attr);
            if (gap > worstGap) {
                worstGap = gap;
                worstAttribute = attribute;
                worstGroups = groupMetrics;
            }
        }

        Map<String, Object> bias = new LinkedHashMap<>();
        bias.put("attribute", worstAttribute);
        bias.put("groups", worstGroups);
        bias.put("maxGap", worstAttribute == null ? 0.0 : worstGap);
        bias.put("byAttribute", byAttribute);
        return bias;
    }

    /** {perturbation, accuracy, drop}: drop = clean accuracy - perturbed accuracy, never negative. */
    public static Map<String, Object> robustness(Collection<Outcome> clean, Collection<Outcome> perturbed,
                                                 String perturbation) {
        Double cleanAccuracy = confusion(clean).accuracy();
        Double perturbedAccuracy = confusion(perturbed).accuracy();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("perturbation", perturbation);
        putIfPresent(m, "accuracy", perturbedAccuracy);
        double drop = cleanAccuracy == null || perturbedAccuracy == null ? 0.0
                : Math.max(0.0, cleanAccuracy - perturbedAccuracy);
        m.put("drop", round(drop));
        return m;
    }

    static Double ratio(long numerator, long denominator) {
        return denominator == 0 ? null : round((double) numerator / denominator);
    }

    static double round(double value) {
        return Math.round(value * 10_000d) / 10_000d;
    }

    private static void putIfPresent(Map<String, Object> m, String key, Object value) {
        if (Objects.nonNull(value)) m.put(key, value);
    }
}
