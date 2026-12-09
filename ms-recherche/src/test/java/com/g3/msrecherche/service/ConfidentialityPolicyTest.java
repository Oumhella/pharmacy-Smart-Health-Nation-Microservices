package com.g3.msrecherche.service;

import com.g3.msrecherche.config.RechercheProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfidentialityPolicyTest {

    private final ConfidentialityPolicy policy = new ConfidentialityPolicy(
            new RechercheProperties(
                    new RechercheProperties.Entrepot(1000),
                    new RechercheProperties.Confidentialite(10),
                    new RechercheProperties.Cors(List.of("http://localhost:5174"))));

    @Test
    void masksCountsStrictlyBelowTheConfiguredThreshold() {
        assertThat(policy.maskCount(0)).isNull();
        assertThat(policy.maskCount(9)).isNull();
        assertThat(policy.maskCount(10)).isEqualTo(10);
        assertThat(policy.maskCount(null)).isNull();
    }

    @Test
    void rejectsNegativeCounts() {
        assertThatThrownBy(() -> policy.maskCount(-1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
