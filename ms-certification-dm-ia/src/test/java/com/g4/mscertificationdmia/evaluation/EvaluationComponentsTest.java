package com.g4.mscertificationdmia.evaluation;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.config.S2Properties;
import com.g4.mscertificationdmia.domain.RiskClass;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EvaluationComponentsTest {

    private static S2Properties.Evaluation props(List<String> allowedHosts) {
        return new S2Properties.Evaluation(Map.of(
                RiskClass.LOW, new S2Properties.Thresholds(0.80, 0.80, 0.10, 0.15),
                RiskClass.HIGH, new S2Properties.Thresholds(0.90, 0.90, 0.05, 0.08)),
                new S2Properties.Prediction(100, 10_000, 15, 1000, 2_000_000, 0.05, allowedHosts));
    }

    // ---------------------------------------------------------------- thresholds

    @Test
    void thresholdsDependOnTheRiskClass() {
        ThresholdService service = new ThresholdService(props(List.of()));
        Map<String, Object> metrics = Map.of("sensitivity", 0.88, "specificity", 0.93);
        Map<String, Object> bias = Map.of("maxGap", 0.04);
        Map<String, Object> robustness = Map.of("drop", 0.05);

        assertThat(service.check(RiskClass.LOW, metrics, bias, robustness)).allMatch(ThresholdService.Check::passed);
        assertThat(service.check(RiskClass.HIGH, metrics, bias, robustness))
                .filteredOn(c -> !c.passed()).extracting(ThresholdService.Check::criterion)
                .containsExactly("minSensitivity");
    }

    @Test
    void aMissingValueNeverPasses() {
        ThresholdService service = new ThresholdService(props(List.of()));
        assertThat(service.check(RiskClass.LOW, Map.of(), Map.of(), Map.of())).noneMatch(ThresholdService.Check::passed);
        assertThatThrownBy(() -> service.check(RiskClass.MEDIUM, Map.of(), Map.of(), Map.of()))
                .isInstanceOf(IllegalStateException.class);
    }

    // ---------------------------------------------------------------- SSRF guard

    @Test
    void internalAddressesAreDetected() throws Exception {
        for (String ip : List.of("127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.14", "169.254.169.254",
                "100.64.0.1", "0.0.0.0", "::1", "fd00::1", "fe80::1")) {
            assertThat(PredictionUrlGuard.isInternal(InetAddress.getByName(ip))).as(ip).isTrue();
        }
        assertThat(PredictionUrlGuard.isInternal(InetAddress.getByName("8.8.8.8"))).isFalse();
    }

    @Test
    void onlyHttpsPublicUrlsUnlessTheHostIsAllowListed() {
        PredictionUrlGuard strict = new PredictionUrlGuard(props(List.of()));
        assertThatThrownBy(() -> strict.validate("http://8.8.8.8/p")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> strict.validate("https://127.0.0.1/p")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> strict.validate("https://a:b@8.8.8.8/p")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> strict.validate("https://8.8.8.8/p#frag")).isInstanceOf(ApiException.class);
        assertThat(strict.validate("https://8.8.8.8/predict").toString()).isEqualTo("https://8.8.8.8/predict");

        PredictionUrlGuard demo = new PredictionUrlGuard(props(List.of("localhost")));
        assertThat(demo.validate("http://localhost:8099/predict").getPort()).isEqualTo(8099);
    }

    // ---------------------------------------------------------------- API key encryption

    @Test
    void apiKeysAreEncryptedWithAesGcm() {
        ApiKeyCipher cipher = new ApiKeyCipher(Base64.getEncoder().encodeToString(new byte[32]));
        String a = cipher.encrypt("secret"), b = cipher.encrypt("secret");
        assertThat(a).isNotEqualTo(b).doesNotContain("secret");          // random IV
        assertThat(cipher.decrypt(a)).isEqualTo("secret");
        assertThatThrownBy(() -> cipher.decrypt(a.substring(0, a.length() - 4) + "AAAA"))
                .isInstanceOf(EvaluationRunException.class);              // tampered ciphertext

        ApiKeyCipher none = new ApiKeyCipher("");
        assertThat(none.isConfigured()).isFalse();
        assertThatThrownBy(() -> none.encrypt("x")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> new ApiKeyCipher(Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalStateException.class);
    }

    // ---------------------------------------------------------------- test-set parsing

    @Test
    void csvTestSetsAreParsedWithTypedFeatures() throws Exception {
        List<TestSetReader.Row> rows = TestSetReader.parseCsv("""
                id,age,sex,region,label
                r1,54,F,"Tanger-Tetouan, Nord",positive
                r2,63.5,M,Rabat,negative
                """);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).features()).containsEntry("age", 54L).containsEntry("region", "Tanger-Tetouan, Nord")
                .doesNotContainKeys("id", "label");
        assertThat(rows.get(1).features()).containsEntry("age", 63.5);
        assertThat(rows.get(1).label()).isEqualTo("negative");

        assertThatThrownBy(() -> TestSetReader.parseCsv("x,y\n1,2\n")).isInstanceOf(EvaluationRunException.class);
        assertThatThrownBy(() -> TestSetReader.parseCsv("id,label\n1,positive,extra\n"))
                .isInstanceOf(EvaluationRunException.class);
    }
}
