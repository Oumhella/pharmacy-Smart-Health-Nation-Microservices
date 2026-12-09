package com.g4.mscertificationdmia.evaluation;

import com.g4.mscertificationdmia.config.S2Properties;
import com.g4.mscertificationdmia.domain.RiskClass;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Compares evaluation results with the configured thresholds of the dossier's risk class (spec 4.2, B.2).
 * The checks are indicators displayed in the report: they never decide on their own.
 */
@Component
public class ThresholdService {

    private final S2Properties.Evaluation props;

    public ThresholdService(S2Properties.Evaluation props) {
        this.props = props;
    }

    public record Check(String criterion, double threshold, Double value, boolean passed) {
        Map<String, Object> asMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("criterion", criterion);
            m.put("threshold", threshold);
            m.put("value", value);
            m.put("passed", passed);
            return m;
        }
    }

    public List<Check> check(RiskClass riskClass, Map<String, Object> metrics, Map<String, Object> bias,
                             Map<String, Object> robustness) {
        S2Properties.Thresholds t = props.thresholdsFor(riskClass);
        List<Check> checks = new ArrayList<>();
        checks.add(atLeast("minSensitivity", t.minSensitivity(), number(metrics, "sensitivity")));
        checks.add(atLeast("minSpecificity", t.minSpecificity(), number(metrics, "specificity")));
        checks.add(atMost("maxBiasGap", t.maxBiasGap(), number(bias, "maxGap")));
        checks.add(atMost("maxRobustnessDrop", t.maxRobustnessDrop(), number(robustness, "drop")));
        return checks;
    }

    public static List<Map<String, Object>> asMaps(List<Check> checks) {
        return checks.stream().map(Check::asMap).toList();
    }

    private static Check atLeast(String name, double threshold, Double value) {
        return new Check(name, threshold, value, value != null && value >= threshold);
    }

    private static Check atMost(String name, double threshold, Double value) {
        return new Check(name, threshold, value, value != null && value <= threshold);
    }

    static Double number(Map<String, Object> map, String key) {
        Object v = map == null ? null : map.get(key);
        return v instanceof Number n ? n.doubleValue() : null;
    }
}
