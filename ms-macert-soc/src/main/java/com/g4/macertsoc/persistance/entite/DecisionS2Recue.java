package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.incident.DecisionS2;
import com.g4.macertsoc.persistance.EntiteVersionnee;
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
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * Décision envoyée par S2 ({@code ms-certification-dm-ia}) sur le certificat d'une IA (§10.5, D18, T20).
 * Plusieurs décisions successives peuvent être enregistrées pour un même incident.
 */
@Entity
@Table(name = "decision_s2")
public class DecisionS2Recue extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Column(name = "reference_s2", nullable = false, length = 64)
    private String referenceS2;

    @Column(name = "ia_id", nullable = false, length = 64)
    private String iaId;

    @Column(name = "certificat_id", length = 64)
    private String certificatId;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 20)
    private DecisionS2 decision;

    @Column(name = "date_decision", nullable = false)
    private Instant dateDecision;

    @Column(name = "commentaire", length = 2000)
    private String commentaire;

    @Column(name = "recue_le", nullable = false)
    private Instant recueLe;

    @Column(name = "recue_de_sub", nullable = false, length = 64)
    private String recueDeSub;

    protected DecisionS2Recue() {
    }

    public DecisionS2Recue(
            Incident incident,
            String referenceS2,
            String iaId,
            String certificatId,
            DecisionS2 decision,
            Instant dateDecision,
            String commentaire,
            Instant recueLe,
            String recueDeSub) {
        this.incident = incident;
        this.referenceS2 = referenceS2;
        this.iaId = iaId;
        this.certificatId = certificatId;
        this.decision = decision;
        this.dateDecision = dateDecision;
        this.commentaire = commentaire;
        this.recueLe = recueLe;
        this.recueDeSub = recueDeSub;
    }

    public Long getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public String getReferenceS2() {
        return referenceS2;
    }

    public String getIaId() {
        return iaId;
    }

    public String getCertificatId() {
        return certificatId;
    }

    public DecisionS2 getDecision() {
        return decision;
    }

    public Instant getDateDecision() {
        return dateDecision;
    }

    public String getCommentaire() {
        return commentaire;
    }

    public Instant getRecueLe() {
        return recueLe;
    }

    public String getRecueDeSub() {
        return recueDeSub;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof DecisionS2Recue other && id != null && Objects.equals(id, other.id));
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

