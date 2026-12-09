package ma.smarthealth.g5.discharge;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "discharge.auth.mode=mock")
@AutoConfigureMockMvc
@ActiveProfiles("local")
class LocalCorsIntegrationTest {
    @Autowired MockMvc mvc;

    @Test void doctorPortalPreflightIsAllowed() throws Exception {
        mvc.perform(options("/api/v1/discharge/my")
                .header("Origin", "http://127.0.0.1:4173")
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "x-local-role"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://127.0.0.1:4173"));
    }

    @Test void unrelatedOriginIsRejected() throws Exception {
        mvc.perform(options("/api/v1/discharge/my")
                .header("Origin", "https://example.com")
                .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());
    }

    @Test void doctorCanSaveReportAcrossLocalOrigins() throws Exception {
        mvc.perform(options("/api/v1/discharge/1/report")
                .header("Origin", "http://127.0.0.1:4173")
                .header("Access-Control-Request-Method", "PUT")
                .header("Access-Control-Request-Headers", "content-type,x-local-role"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://127.0.0.1:4173"));
    }
}
