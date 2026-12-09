package com.g4.mscertificationdmia.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashMap;
import java.util.Map;

/** Option A (spec 7.3 "Enter manual results"). Every ratio is between 0 and 1. */
public record ManualResultsRequest(
        @NotNull @Valid Metrics metrics,
        @NotNull @Valid Bias bias,
        @NotNull @Valid Robustness robustness,
        @Size(max = 4000) String notes) {

    public record Metrics(
            @DecimalMin("0") @DecimalMax("1") Double accuracy,
            @NotNull @DecimalMin("0") @DecimalMax("1") Double sensitivity,
            @NotNull @DecimalMin("0") @DecimalMax("1") Double specificity,
            @DecimalMin("0") @DecimalMax("1") Double f1) {

        public Map<String, Object> asMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            if (accuracy != null) m.put("accuracy", accuracy);
            m.put("sensitivity", sensitivity);
            m.put("specificity", specificity);
            if (f1 != null) m.put("f1", f1);
            return m;
        }
    }

    /** groups: per subgroup value, its metrics (e.g. {"F": {"sensitivity": 0.87}}). */
    public record Bias(
            @NotBlank @Size(max = 60) String attribute,
            @Size(max = 50) Map<@Size(max = 60) String, Map<@Size(max = 30) String, @DecimalMin("0") @DecimalMax("1") Double>> groups,
            @NotNull @DecimalMin("0") @DecimalMax("1") Double maxGap) {

        public Map<String, Object> asMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("attribute", attribute.trim());
            m.put("groups", groups == null ? Map.of() : groups);
            m.put("maxGap", maxGap);
            return m;
        }
    }

    public record Robustness(
            @NotBlank @Size(max = 60) String perturbation,
            @DecimalMin("0") @DecimalMax("1") Double accuracy,
            @NotNull @DecimalMin("0") @DecimalMax("1") Double drop) {

        public Map<String, Object> asMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("perturbation", perturbation.trim());
            if (accuracy != null) m.put("accuracy", accuracy);
            m.put("drop", drop);
            return m;
        }
    }
}
