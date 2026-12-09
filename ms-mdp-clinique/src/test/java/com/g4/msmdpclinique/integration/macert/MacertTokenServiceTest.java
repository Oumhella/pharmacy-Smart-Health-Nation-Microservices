package com.g4.msmdpclinique.integration.macert;

import com.g4.msmdpclinique.integration.macert.MacertTestSupport.MutableClock;
import com.g4.msmdpclinique.integration.macert.MacertTokenService.MacertTokenException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MacertTokenServiceTest {

    private static final String BASIC = "Basic " + Base64.getEncoder()
            .encodeToString("ms-mdp-clinique:secret".getBytes(StandardCharsets.UTF_8));

    private MockRestServiceServer server;
    private MutableClock clock;
    private MacertTokenService tokens;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        clock = new MutableClock(Instant.parse("2026-06-10T12:00:00Z"));
        tokens = new MacertTokenService(builder.build(), MacertTestSupport.properties("secret"), clock);
    }

    private void expectToken(String token, int expiresIn) {
        server.expect(requestTo(MacertTestSupport.TOKEN_URI))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, BASIC))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string("grant_type=client_credentials"))
                .andRespond(withSuccess(
                        "{\"access_token\":\"%s\",\"token_type\":\"Bearer\",\"expires_in\":%d}".formatted(token, expiresIn),
                        MediaType.APPLICATION_JSON));
    }

    @Test
    void asksForAClientCredentialsTokenWithBasicAuthAndKeepsIt() {
        expectToken("tok-1", 900);

        assertThat(tokens.token()).isEqualTo("tok-1");
        // Still valid: no second request (the server has none left to answer).
        clock.advance(Duration.ofMinutes(5));
        assertThat(tokens.token()).isEqualTo("tok-1");
        server.verify();
    }

    /** Read back as G1's authorization server reads it: Base64, then form-decoding. */
    @Test
    void aSecretWithPlusOrPercentReachesTheServerUnchanged() {
        String secret = "a+b/c=d%2F e:f";
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer strict = MockRestServiceServer.bindTo(builder).build();
        strict.expect(requestTo(MacertTestSupport.TOKEN_URI))
                .andExpect(request -> {
                    String basic = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION).substring("Basic ".length());
                    String[] sent = new String(Base64.getDecoder().decode(basic), StandardCharsets.UTF_8).split(":", 2);
                    assertThat(URLDecoder.decode(sent[0], StandardCharsets.UTF_8)).isEqualTo("ms-mdp-clinique");
                    assertThat(URLDecoder.decode(sent[1], StandardCharsets.UTF_8)).isEqualTo(secret);
                })
                .andRespond(withSuccess("{\"access_token\":\"tok-1\"}", MediaType.APPLICATION_JSON));

        assertThat(new MacertTokenService(builder.build(), MacertTestSupport.properties(secret), clock).token())
                .isEqualTo("tok-1");
        strict.verify();
    }

    @Test
    void fetchesANewOneJustBeforeTheOldOneExpires() {
        expectToken("tok-1", 900);
        expectToken("tok-2", 900);

        assertThat(tokens.token()).isEqualTo("tok-1");
        clock.advance(Duration.ofSeconds(869));
        assertThat(tokens.token()).isEqualTo("tok-1");
        clock.advance(Duration.ofSeconds(2));
        assertThat(tokens.token()).isEqualTo("tok-2");
        server.verify();
    }

    @Test
    void invalidateForcesANewToken() {
        expectToken("tok-1", 900);
        expectToken("tok-2", 900);

        assertThat(tokens.token()).isEqualTo("tok-1");
        tokens.invalidate();
        assertThat(tokens.token()).isEqualTo("tok-2");
        server.verify();
    }

    @Test
    void anErrorFromTheTokenEndpointIsReportedNotCached() {
        server.expect(requestTo(MacertTestSupport.TOKEN_URI)).andRespond(withServerError());
        expectToken("tok-1", 900);

        assertThatThrownBy(tokens::token).isInstanceOf(MacertTokenException.class);
        assertThat(tokens.token()).isEqualTo("tok-1");
    }

    @Test
    void aResponseWithoutAnAccessTokenIsRefused() {
        server.expect(requestTo(MacertTestSupport.TOKEN_URI))
                .andRespond(withSuccess("{\"token_type\":\"Bearer\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(tokens::token).isInstanceOf(MacertTokenException.class);
    }
}
