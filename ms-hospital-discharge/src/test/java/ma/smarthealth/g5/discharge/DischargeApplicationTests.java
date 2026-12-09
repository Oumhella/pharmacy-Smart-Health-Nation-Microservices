package ma.smarthealth.g5.discharge;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:discharge_test;MODE=MySQL",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "eureka.client.enabled=false"
})
class DischargeApplicationTests {
    @Autowired TestRestTemplate client;

    @Test void healthIsPublicAndOtherRequestsRequireAuthentication() {
        assertThat(client.getForEntity("/actuator/health", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(client.getForEntity("/api/v1/discharge/test", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
