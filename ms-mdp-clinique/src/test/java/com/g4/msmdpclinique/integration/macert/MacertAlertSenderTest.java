package com.g4.msmdpclinique.integration.macert;

import com.g4.msmdpclinique.AbstractMongoIntegrationTest;
import com.g4.msmdpclinique.config.MacertProperties;
import com.g4.msmdpclinique.integration.macert.MacertTestSupport.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpStatus.ACCEPTED;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

/** Delivery to S3 with the HTTP side replaced by a mock server and the outbox in a real MongoDB. */
@SpringBootTest(properties = {
        "mdp.minio.access-key=test",
        "mdp.minio.secret-key=test",
        "eureka.client.enabled=false"
})
class MacertAlertSenderTest extends AbstractMongoIntegrationTest {

    private static final Instant START = Instant.parse("2026-06-10T12:00:00Z");
    private static final String ID = "mdp-ACCES_ANORMAL-uid-doc-1-" + START.getEpochSecond();
    private static final String BODY = "{\"source\":\"ms-mdp-clinique\",\"type\":\"ACCES_ANORMAL\","
            + "\"gravite_estimee\":\"GRAVE\",\"date_detection\":\"2026-06-10T12:00:00Z\",\"compte_uid\":\"uid-doc-1\","
            + "\"cible\":\"COMPTE\",\"description\":\"50 dossiers patients distincts consultés par le même compte en 1 h, seuil 50.\"}";

    @Autowired MacertAlertRepository alerts;

    private MockRestServiceServer server;
    private MutableClock clock;
    private MacertAlertSender sender;

    @BeforeEach
    void setUp() {
        alerts.deleteAll();
        sender = senderWith("secret");
    }

    private MacertAlertSender senderWith(String secret) {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        clock = new MutableClock(START);
        MacertProperties properties = MacertTestSupport.properties(secret);
        RestClient http = builder.build();
        MacertTokenService tokens = new MacertTokenService(http, properties, clock);
        return new MacertAlertSender(alerts, new MacertClient(http, tokens, properties), properties, clock);
    }

    private MacertAlert queue() {
        return alerts.insert(MacertAlert.pending(ID, "uid-doc-1", "ACCES_ANORMAL", "DAY", START, BODY));
    }

    private void expectToken(String token) {
        server.expect(requestTo(MacertTestSupport.TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\":\"" + token + "\",\"expires_in\":900}",
                        MediaType.APPLICATION_JSON));
    }

    private ResponseActions expectAlert(String token) {
        return server.expect(requestTo(MacertTestSupport.EVENTS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(header("Idempotency-Key", ID))
                .andExpect(header("X-Correlation-ID", org.hamcrest.Matchers.not(org.hamcrest.Matchers.emptyOrNullString())))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().bytes(BODY.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private MacertAlert stored() {
        return alerts.findById(ID).orElseThrow();
    }

    @Test
    void anAcceptedAlertIsMarkedSentWithTheExactBodyAndKey() {
        queue();
        expectToken("tok-1");
        expectAlert("tok-1").andRespond(withStatus(ACCEPTED));

        assertThat(sender.deliverDue()).isEqualTo(1);

        assertThat(stored().status()).isEqualTo(MacertAlert.Status.SENT);
        assertThat(stored().attempts()).isEqualTo(1);
        server.verify();
        // Nothing left to send: another pass makes no request.
        assertThat(sender.deliverDue()).isZero();
    }

    @Test
    void aBusyS3IsRetriedLaterWithTheSameKeyAndBody() {
        queue();
        expectToken("tok-1");
        expectAlert("tok-1").andRespond(withStatus(SERVICE_UNAVAILABLE));
        expectAlert("tok-1").andRespond(withStatus(ACCEPTED));

        assertThat(sender.deliverDue()).isZero();
        MacertAlert waiting = stored();
        assertThat(waiting.status()).isEqualTo(MacertAlert.Status.PENDING);
        assertThat(waiting.attempts()).isEqualTo(1);
        assertThat(waiting.nextAttemptAt()).isEqualTo(START.plus(Duration.ofMinutes(1)));
        assertThat(waiting.lastError()).contains("503");

        // Not due yet: no request.
        clock.advance(Duration.ofSeconds(30));
        assertThat(sender.deliverDue()).isZero();

        clock.advance(Duration.ofSeconds(31));
        assertThat(sender.deliverDue()).isEqualTo(1);
        assertThat(stored().status()).isEqualTo(MacertAlert.Status.SENT);
        server.verify();
    }

    @Test
    void theWaitGrowsOneFiveFifteenThenSixtyMinutes() {
        queue();
        expectToken("tok-1");
        for (int i = 0; i < 3; i++) {
            expectAlert("tok-1").andRespond(withStatus(SERVICE_UNAVAILABLE));
        }
        // The fourth try comes 21 minutes in, after the first token (15 min) has run out.
        expectToken("tok-2");
        expectAlert("tok-2").andRespond(withStatus(SERVICE_UNAVAILABLE));

        long[] minutes = {1, 5, 15, 60};
        for (long wait : minutes) {
            sender.deliverDue();
            assertThat(stored().nextAttemptAt()).isEqualTo(clock.instant().plus(Duration.ofMinutes(wait)));
            clock.advance(Duration.ofMinutes(wait));
        }
        server.verify();
    }

    @Test
    void aRefusalIsFinalAndNeverResent() {
        queue();
        expectToken("tok-1");
        expectAlert("tok-1").andRespond(withStatus(BAD_REQUEST));

        sender.deliverDue();

        assertThat(stored().status()).isEqualTo(MacertAlert.Status.FAILED);
        assertThat(stored().lastError()).contains("400");
        clock.advance(Duration.ofHours(3));
        assertThat(sender.deliverDue()).isZero();
        server.verify();
    }

    @Test
    void aConflictIsFinalToo() {
        queue();
        expectToken("tok-1");
        expectAlert("tok-1").andRespond(withStatus(CONFLICT));

        sender.deliverDue();

        assertThat(stored().status()).isEqualTo(MacertAlert.Status.FAILED);
        assertThat(stored().lastError()).contains("409");
    }

    @Test
    void anExpiredTokenIsReplacedOnceAndTheAlertGoesThrough() {
        queue();
        expectToken("tok-1");
        expectAlert("tok-1").andRespond(withStatus(UNAUTHORIZED));
        expectToken("tok-2");
        expectAlert("tok-2").andRespond(withStatus(ACCEPTED));

        assertThat(sender.deliverDue()).isEqualTo(1);

        assertThat(stored().status()).isEqualTo(MacertAlert.Status.SENT);
        server.verify();
    }

    @Test
    void aSecond401WithAFreshTokenIsFinal() {
        queue();
        expectToken("tok-1");
        expectAlert("tok-1").andRespond(withStatus(UNAUTHORIZED));
        expectToken("tok-2");
        expectAlert("tok-2").andRespond(withStatus(UNAUTHORIZED));

        sender.deliverDue();

        assertThat(stored().status()).isEqualTo(MacertAlert.Status.FAILED);
        assertThat(stored().lastError()).contains("401");
        server.verify();
    }

    @Test
    void aTokenEndpointThatIsDownKeepsTheAlertQueued() {
        queue();
        server.expect(requestTo(MacertTestSupport.TOKEN_URI)).andRespond(withServerError());

        assertThat(sender.deliverDue()).isZero();

        assertThat(stored().status()).isEqualTo(MacertAlert.Status.PENDING);
        assertThat(stored().attempts()).isEqualTo(1);
        assertThat(stored().nextAttemptAt()).isEqualTo(START.plus(Duration.ofMinutes(1)));
        server.verify();
    }

    @Test
    void aTimeoutOrDroppedConnectionIsRetried() {
        queue();
        expectToken("tok-1");
        expectAlert("tok-1").andRespond(withException(new IOException("connection reset")));

        sender.deliverDue();

        assertThat(stored().status()).isEqualTo(MacertAlert.Status.PENDING);
        assertThat(stored().lastError()).contains("no answer");
    }

    @Test
    void anAlertS3NeverAcceptedIsGivenUpAfter24Hours() {
        alerts.insert(new MacertAlert(ID, "uid-doc-1", "ACCES_ANORMAL", "DAY", START.minus(Duration.ofHours(25)),
                BODY, MacertAlert.Status.PENDING, 30, START, "503"));
        expectToken("tok-1");
        expectAlert("tok-1").andRespond(withStatus(SERVICE_UNAVAILABLE));

        sender.deliverDue();

        assertThat(stored().status()).isEqualTo(MacertAlert.Status.FAILED);
        assertThat(stored().lastError()).contains("given up");
    }

    @Test
    void nothingIsSentWithoutTheClientSecret() {
        MacertAlertSender inactive = senderWith("");
        queue();

        assertThat(inactive.deliverDue()).isZero();

        assertThat(stored().status()).isEqualTo(MacertAlert.Status.PENDING);
        server.verify();
    }
}
