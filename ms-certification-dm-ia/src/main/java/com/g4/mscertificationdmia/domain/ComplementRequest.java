package com.g4.mscertificationdmia.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "complement_request")
public class ComplementRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "dossier_id", nullable = false)
    private UUID dossierId;

    @Column(name = "requested_by_uid", nullable = false)
    private String requestedByUid;

    @Column(nullable = false)
    private String message;

    @Column(nullable = false)
    private int round;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(name = "answered_at")
    private Instant answeredAt;

    protected ComplementRequest() {}

    public static ComplementRequest create(UUID dossierId, String requestedByUid, String message,
                                           int round, Instant requestedAt, Instant dueAt) {
        var c = new ComplementRequest();
        c.dossierId = dossierId;
        c.requestedByUid = requestedByUid;
        c.message = message;
        c.round = round;
        c.requestedAt = requestedAt;
        c.dueAt = dueAt;
        return c;
    }

    public void markAnswered(Instant when) {
        if (this.answeredAt == null) {
            this.answeredAt = when;
        }
    }

    public UUID getId() { return id; }
    public UUID getDossierId() { return dossierId; }
    public String getRequestedByUid() { return requestedByUid; }
    public String getMessage() { return message; }
    public int getRound() { return round; }
    public Instant getRequestedAt() { return requestedAt; }
    public Instant getDueAt() { return dueAt; }
    public Instant getAnsweredAt() { return answeredAt; }
}
