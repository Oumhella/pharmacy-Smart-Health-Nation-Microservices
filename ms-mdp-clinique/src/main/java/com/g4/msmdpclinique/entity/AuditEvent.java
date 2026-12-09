package com.g4.msmdpclinique.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;

/** DPI_Reference.md §2.3. Its own collection, never embedded. */
@Document("audit_events")
public record AuditEvent(
        @Id String id,
        String action,
        Instant recorded,
        String outcome,
        Agent agent,
        EntityRef entity,
        String scope,
        String reason) {

    /**
     * {@code identity} is the G1 {@code uid} (the token subject for machines); {@code inpe} a secondary
     * business id; {@code etablissement} the account's {@code etablissement_actif} at the time of access.
     */
    public record Agent(String type, String identity, String inpe, String role, String network,
                        String etablissement) {
    }

    public record EntityRef(
            String resource,
            @Field("id") String id,
            @Field("patient_id") @JsonProperty("patient_id") String patientId) {
    }
}
