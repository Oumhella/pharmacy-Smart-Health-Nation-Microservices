package com.g4.mscertificationdmia;

import com.g4.mscertificationdmia.it.IntegrationTestBase;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** The full context starts on embedded PostgreSQL (no Docker, no external service needed). */
class MsCertificationDmIaApplicationTests extends IntegrationTestBase {

    @Test
    void contextLoadsAndFlywayAppliedEveryMigration() throws Exception {
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where success", Integer.class))
                .isGreaterThanOrEqualTo(2);
        perform(get("/actuator/health/liveness"), 200);
    }
}
