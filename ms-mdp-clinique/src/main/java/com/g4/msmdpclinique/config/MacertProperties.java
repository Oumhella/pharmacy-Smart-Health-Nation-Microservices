package com.g4.msmdpclinique.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Alerts to S3 / maCERT (conventions.md §12). Detection and delivery run only while {@link #active()}: the
 * feature is on by default but stays off until the service-client secret is set, so a dev or test run never
 * reaches for the network.
 */
@ConfigurationProperties("mdp.macert")
public record MacertProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("http://api-gateway:8080/api/v1/macert/evenements") String eventsUrl,
        @DefaultValue("http://api-gateway:8080/oauth2/token") String tokenUri,
        @DefaultValue("ms-mdp-clinique") String clientId,
        @DefaultValue("") String clientSecret,
        /** Distinct patients one account may open in {@code dayWindow} before an alert (S3 doc §11.4). */
        @DefaultValue("50") int dayThreshold,
        @DefaultValue("PT1H") Duration dayWindow,
        /** Distinct patients one account may open between {@code nightStartHour} and {@code nightEndHour}. */
        @DefaultValue("10") int nightThreshold,
        @DefaultValue("Africa/Casablanca") String nightZone,
        @DefaultValue("0") int nightStartHour,
        @DefaultValue("5") int nightEndHour,
        /** No second alert of the same type for the same account within this time (anti-avalanche). */
        @DefaultValue("PT1H") Duration cooldown,
        /** Severity of {@code ACCES_ANORMAL}. */
        @DefaultValue("GRAVE") String gravite,
        @DefaultValue("PT60S") Duration scanInterval,
        @DefaultValue("PT30S") Duration sendInterval,
        /** An alert S3 still has not accepted after this long is given up (S3 doc §11.6). */
        @DefaultValue("PT24H") Duration giveUpAfter,
        @DefaultValue("PT5S") Duration connectTimeout,
        @DefaultValue("PT10S") Duration readTimeout,
        /** How long a receptionist's read waits before it is judged: time to register the consultation. */
        @DefaultValue("PT10M") Duration outOfEstablishmentSettle,
        /** How much longer the first such read is held, so that one alert counts the reads that follow it. */
        @DefaultValue("PT10M") Duration outOfEstablishmentCollect,
        /** Distinct patients in one {@code ACCES_HORS_ETABLISSEMENT} alert from which it is GRAVE, not MOYEN. */
        @DefaultValue("5") int outOfEstablishmentGraveThreshold) {

    public boolean active() {
        return enabled && clientSecret != null && !clientSecret.isBlank();
    }
}
