package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.incident.ClasseRisqueIa;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.StatutNotificationM2;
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
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * Outbox transactionnelle de notification M2 vers S2 ({@code ms-certification-dm-ia}) (§10.2, D2, T18).
 * Enregistrée dans la même transaction que la qualification de l'incident.
 */
@Entity
@Table(name = "outbox_m2")
public class OutboxM2 extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false, unique = true)
    private Incident incident;

    @Column(name = "incident_numero", nullable = false, length = 32)
    private String incidentNumero;

    @Column(name = "ia_id", nullable = false, length = 64)
    private String iaId;

    @Column(name = "certificat_id", length = 64)
    private String certificatId;

    @Enumerated(EnumType.STRING)
    @Column(name = "classe_risque", length = 20)
    private ClasseRisqueIa classeRisque;

    @Enumerated(EnumType.STRING)
    @Column(name = "gravite", nullable = false, length = 20)
    private Gravite gravite;

    @Column(name = "etablissement_id", length = 64)
    private String etablissementId;

    @Column(name = "date_qualification", nullable = false)
    private Instant dateQualification;

    @Column(name = "resume", nullable = false, length = 1000)
    private String resume;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 32)
    private StatutNotificationM2 statut;

    @Column(name = "tentatives", nullable = false)
    private int tentatives;

    @Column(name = "prochaine_tentative_le", nullable = false)
    private Instant prochaineTentativeLe;

    @Column(name = "derniere_tentative_le")
    private Instant derniereTentativeLe;

    @Column(name = "reference_s2", length = 64)
    private String referenceS2;

    @Column(name = "acquitte_le")
    private Instant acquitteLe;

    @Column(name = "dernier_erreur", length = 500)
    private String dernierErreur;

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    @Column(name = "modifie_le", nullable = false)
    private Instant modifieLe;

    protected OutboxM2() {
    }

    public OutboxM2(
            Incident incident,
            String incidentNumero,
            String iaId,
            String certificatId,
            ClasseRisqueIa classeRisque,
            Gravite gravite,
            String etablissementId,
            Instant dateQualification,
            String resume,
            Instant maintenant) {
        this.incident = incident;
        this.incidentNumero = incidentNumero;
        this.iaId = iaId;
        this.certificatId = certificatId;
        this.classeRisque = classeRisque;
        this.gravite = gravite;
        this.etablissementId = etablissementId;
        this.dateQualification = dateQualification;
        this.resume = resume;
        this.statut = StatutNotificationM2.EN_ATTENTE;
        this.tentatives = 0;
        this.prochaineTentativeLe = maintenant;
        this.creeLe = maintenant;
        this.modifieLe = maintenant;
    }

    public Long getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public String getIncidentNumero() {
        return incidentNumero;
    }

    public String getIaId() {
        return iaId;
    }

    public String getCertificatId() {
        return certificatId;
    }

    public ClasseRisqueIa getClasseRisque() {
        return classeRisque;
    }

    public void setClasseRisque(ClasseRisqueIa classeRisque) {
        this.classeRisque = classeRisque;
    }

    public Gravite getGravite() {
        return gravite;
    }

    public String getEtablissementId() {
        return etablissementId;
    }

    public Instant getDateQualification() {
        return dateQualification;
    }

    public String getResume() {
        return resume;
    }

    public StatutNotificationM2 getStatut() {
        return statut;
    }

    public void setStatut(StatutNotificationM2 statut) {
        this.statut = statut;
    }

    public int getTentatives() {
        return tentatives;
    }

    public void setTentatives(int tentatives) {
        this.tentatives = tentatives;
    }

    public Instant getProchaineTentativeLe() {
        return prochaineTentativeLe;
    }

    public void setProchaineTentativeLe(Instant prochaineTentativeLe) {
        this.prochaineTentativeLe = prochaineTentativeLe;
    }

    public Instant getDerniereTentativeLe() {
        return derniereTentativeLe;
    }

    public void setDerniereTentativeLe(Instant derniereTentativeLe) {
        this.derniereTentativeLe = derniereTentativeLe;
    }

    public String getReferenceS2() {
        return referenceS2;
    }

    public void setReferenceS2(String referenceS2) {
        this.referenceS2 = referenceS2;
    }

    public Instant getAcquitteLe() {
        return acquitteLe;
    }

    public void setAcquitteLe(Instant acquitteLe) {
        this.acquitteLe = acquitteLe;
    }

    public String getDernierErreur() {
        return dernierErreur;
    }

    public void setDernierErreur(String dernierErreur) {
        this.dernierErreur = dernierErreur;
    }

    public Instant getCreeLe() {
        return creeLe;
    }

    public Instant getModifieLe() {
        return modifieLe;
    }

    public void setModifieLe(Instant modifieLe) {
        this.modifieLe = modifieLe;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof OutboxM2 other && Objects.equals(incidentNumero, other.incidentNumero));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(incidentNumero);
    }
}

