package com.g4.msmdpclinique.integration.macert;

import com.g4.msmdpclinique.config.MacertProperties;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Shared by the S3 alert tests: properties with the documented defaults, and a clock a test can move. */
final class MacertTestSupport {

    static final String EVENTS_URL = "http://s3.test/api/v1/macert/evenements";
    static final String TOKEN_URI = "http://gateway.test/oauth2/token";

    private MacertTestSupport() {
    }

    static MacertProperties properties(String secret) {
        return new MacertProperties(true, EVENTS_URL, TOKEN_URI, "ms-mdp-clinique", secret, 50,
                Duration.ofHours(1), 10, "Africa/Casablanca", 0, 5, Duration.ofHours(1), "GRAVE",
                Duration.ofSeconds(60), Duration.ofSeconds(30), Duration.ofHours(24), Duration.ofSeconds(5),
                Duration.ofSeconds(10), Duration.ofMinutes(10), Duration.ofMinutes(10), 5);
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
