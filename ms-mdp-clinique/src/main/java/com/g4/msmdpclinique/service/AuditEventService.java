package com.g4.msmdpclinique.service;

import com.g4.msmdpclinique.entity.AuditEvent;
import com.g4.msmdpclinique.repository.AuditEventRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;

/** The only writer of {@code audit_events} (conventions.md §4). */
@Service
public class AuditEventService {

    public static final String ACTION_CREATE = "C";
    public static final String ACTION_UPDATE = "U";
    public static final String ACTION_READ = "R";
    public static final String OUTCOME_SUCCESS = "0";
    public static final String OUTCOME_REFUSED = "4";

    private final AuditEventRepository events;
    private final SequenceService sequences;

    public AuditEventService(AuditEventRepository events, SequenceService sequences) {
        this.events = events;
        this.sequences = sequences;
    }

    public AuditEvent record(String action, String outcome, AuthenticatedUser caller, String role,
            AuditEvent.EntityRef entity, String scope, String reason) {
        return events.insert(new AuditEvent(
                sequences.nextId("audit_events", "aud"),
                action,
                Instant.now(),
                outcome,
                new AuditEvent.Agent(caller.type(), caller.auditIdentity(), caller.inpe(), role, caller.network(),
                        caller.etablissement()),
                entity,
                scope,
                reason));
    }
}
