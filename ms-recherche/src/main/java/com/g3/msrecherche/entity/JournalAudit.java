package com.g3.msrecherche.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/** Trace d'une opération sensible. */
@Entity
@Table(name = "journal_audit")
public class JournalAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "acteur_id", nullable = false, length = 100)
    private String acteurId;

    @Column(length = 50)
    private String role;

    @Column(nullable = false, length = 100)
    private String action;

    private String ressource;

    @Column(columnDefinition = "TEXT")
    private String details;

    @Column(name = "date_action", nullable = false)
    private Instant dateAction;

    @PrePersist
    void onCreate() {
        dateAction = Instant.now();
    }

    public Long getId() { return id; }
    public String getActeurId() { return acteurId; }
    public void setActeurId(String acteurId) { this.acteurId = acteurId; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getRessource() { return ressource; }
    public void setRessource(String ressource) { this.ressource = ressource; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public Instant getDateAction() { return dateAction; }
}
