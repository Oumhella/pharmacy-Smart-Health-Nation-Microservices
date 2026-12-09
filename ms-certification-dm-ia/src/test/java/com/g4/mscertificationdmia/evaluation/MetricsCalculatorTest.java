package com.g4.mscertificationdmia.evaluation;

import com.g4.mscertificationdmia.evaluation.MetricsCalculator.Outcome;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MetricsCalculatorTest {

    private static Outcome o(String expected, String predicted, String sex) {
        return new Outcome(expected, predicted, Map.of("sex", sex));
    }

    @Test
    void computesPerformanceFromTheConfusionMatrix() {
        // TP=3, FN=1, TN=4, FP=2
        List<Outcome> outcomes = List.of(
                o("positive", "positive", "F"), o("positive", "positive", "F"), o("positive", "positive", "M"),
                o("positive", "negative", "M"),
                o("negative", "negative", "F"), o("negative", "negative", "F"), o("negative", "negative", "M"),
                o("negative", "negative", "M"), o("negative", "positive", "F"), o("negative", "positive", "M"));

        Map<String, Object> m = MetricsCalculator.performance(outcomes);

        assertThat(m.get("accuracy")).isEqualTo(0.7);
        assertThat(m.get("sensitivity")).isEqualTo(0.75);
        assertThat(m.get("specificity")).isEqualTo(0.6667);
        assertThat(m.get("f1")).isEqualTo(0.6667);   // precision 0.6, recall 0.75
        assertThat(m.get("records")).isEqualTo(10L);
    }

    @Test
    void acceptsTheUsualSpellingsOfThePositiveClass() {
        assertThat(MetricsCalculator.isPositive("Positive")).isTrue();
        assertThat(MetricsCalculator.isPositive("1")).isTrue();
        assertThat(MetricsCalculator.isPositive("TRUE")).isTrue();
        assertThat(MetricsCalculator.isPositive("negative")).isFalse();
        assertThat(MetricsCalculator.isPositive(null)).isFalse();
    }

    @Test
    void undefinedRatiosAreOmittedInsteadOfBeingFalse() {
        Map<String, Object> m = MetricsCalculator.performance(List.of(o("negative", "negative", "F")));
        assertThat(m).doesNotContainKey("sensitivity").containsEntry("specificity", 1.0);
    }

    @Test
    void biasReportsTheLargestSensitivityGapBetweenSubgroups() {
        List<Outcome> outcomes = List.of(
                o("positive", "positive", "F"), o("positive", "positive", "F"),     // F: sensitivity 1.0
                o("positive", "positive", "M"), o("positive", "negative", "M"));    // M: sensitivity 0.5

        Map<String, Object> bias = MetricsCalculator.bias(outcomes, List.of("sex", "absent"));

        assertThat(bias.get("attribute")).isEqualTo("sex");
        assertThat(bias.get("maxGap")).isEqualTo(0.5);
        assertThat(((Map<?, ?>) bias.get("groups")).keySet()).map(Object::toString).containsExactly("F", "M");
        assertThat(((Map<?, ?>) bias.get("byAttribute")).keySet()).map(Object::toString).containsExactly("sex");
    }

    @Test
    void robustnessIsTheAccuracyDropOnPerturbedInputs() {
        List<Outcome> clean = List.of(o("positive", "positive", "F"), o("negative", "negative", "F"));
        List<Outcome> noisy = List.of(o("positive", "positive", "F"), o("negative", "positive", "F"));

        Map<String, Object> r = MetricsCalculator.robustness(clean, noisy, "gaussian_noise");

        assertThat(r).containsEntry("perturbation", "gaussian_noise").containsEntry("accuracy", 0.5)
                .containsEntry("drop", 0.5);
        assertThat(MetricsCalculator.robustness(noisy, clean, "x").get("drop")).isEqualTo(0.0);   // never negative
    }
}
