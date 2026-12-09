package com.g3.msrecherche.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;

/** Décision (acceptation / refus) enregistrée par un membre du comité. */
@Entity
@Table(name = "decision_comite")
public class DecisionComite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "projet_id", nullable = false)
    private Projet projet;

    @Enumerated(EnumType.STRING)
    @Column(name = "type_decision", nullable = false, length = 20)
    private TypeDecision typeDecision;

    @Column(columnDefinition = "TEXT")
    private String commentaire;

    @Column(name = "membre_comite_id", nullable = false, length = 100)
    private String membreComiteId;

    @Column(name = "date_decision", nullable = false)
    private Instant dateDecision;

    @PrePersist
    void onCreate() {
        dateDecision = Instant.now();
    }

    public Long getId() { return id; }
    public Projet getProjet() { return projet; }
    public void setProjet(Projet projet) { this.projet = projet; }
    public TypeDecision getTypeDecision() { return typeDecision; }
    public void setTypeDecision(TypeDecision typeDecision) { this.typeDecision = typeDecision; }
    public String getCommentaire() { return commentaire; }
    public void setCommentaire(String commentaire) { this.commentaire = commentaire; }
    public String getMembreComiteId() { return membreComiteId; }
    public void setMembreComiteId(String membreComiteId) { this.membreComiteId = membreComiteId; }
    public Instant getDateDecision() { return dateDecision; }
}
