package com.g4.mscertificationdmia.config;

import com.g4.mscertificationdmia.domain.RiskClass;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;
import java.util.Map;

/** Person 2 settings (spec appendix B.1, S3 contract v2.3). Every value can be overridden by environment variables. */
public final class S2Properties {

    private S2Properties() {}

    @ConfigurationProperties(prefix = "s2.recertification")
    public record Recertification(@DefaultValue("24") int periodMonths) {}

    /** Pass/fail thresholds per risk class (thresholds.yml). Indicators only: the decision stays human. */
    @ConfigurationProperties(prefix = "s2.evaluation")
    public record Evaluation(Map<RiskClass, Thresholds> thresholds, @DefaultValue Prediction prediction) {

        public Thresholds thresholdsFor(RiskClass riskClass) {
            Thresholds t = thresholds == null ? null : thresholds.get(riskClass);
            if (t == null) throw new IllegalStateException("No evaluation thresholds configured for " + riskClass);
            return t;
        }
    }

    public record Thresholds(double minSensitivity, double minSpecificity, double maxBiasGap,
                             double maxRobustnessDrop) {}

    /** Option B guards (spec 4.2, 10.4). */
    public record Prediction(
            @DefaultValue("100") int batchSize,
            @DefaultValue("10000") int timeoutMs,
            @DefaultValue("15") int maxRunMinutes,
            @DefaultValue("1000") int sampleSize,
            @DefaultValue("2000000") int maxResponseBytes,
            @DefaultValue("0.05") double noiseRatio,
            @DefaultValue List<String> allowedHosts) {}

    /** S3 (ms-macert-soc): where decisions are delivered (S3 contract v2.3 10.5). Empty base URL = delivery paused. */
    @ConfigurationProperties(prefix = "s2.s3")
    public record S3(String baseUrl,
                     @DefaultValue("/api/v1/macert/incidents/{incidentId}/decisions-s2") String decisionsPath,
                     @DefaultValue("5000") int timeoutMs,
                     @DefaultValue("s2-service") String clientRegistrationId,
                     @DefaultValue("24") int retryWindowHours) {}
}
