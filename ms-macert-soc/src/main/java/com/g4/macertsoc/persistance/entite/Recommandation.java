package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.incident.DestinataireType;
import com.g4.macertsoc.incident.GroupePlateforme;
import com.g4.macertsoc.incident.StatutRecommandation;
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

/** Recommandation adressée par S3 à un groupe ou à un établissement (§9.5, §12). */
@Entity
@Table(name = "recommandation")
public class Recommandation extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "identifiant", nullable = false, unique = true, length = 32)
    private String identifiant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Enumerated(EnumType.STRING)
    @Column(name = "destinataire_type", nullable = false, length = 20)
    private DestinataireType destinataireType;

    @Enumerated(EnumType.STRING)
    @Column(name = "groupe", length = 16)
    private GroupePlateforme groupe;

    @Column(name = "service", length = 64)
    private String service;

    @Column(name = "etablissement_id", length = 64)
    private String etablissementId;

    @Column(name = "action", nullable = false, length = 1000)
    private String action;

    @Column(name = "contexte", length = 1000)
    private String contexte;

    @Column(name = "echeance", nullable = false)
    private Instant echeance;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 20)
    private StatutRecommandation statut;

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    @Column(name = "cree_par_uid", nullable = false, length = 64)
    private String creeParUid;

    @Column(name = "commentaire", length = 2000)
    private String commentaire;

    @Column(name = "confirme_par_uid", length = 64)
    private String confirmeParUid;

    @Column(name = "confirme_le")
    private Instant confirmeLe;

    @Column(name = "modifie_le", nullable = false)
    private Instant modifieLe;

    protected Recommandation() {
    }

    public static Recommandation pourGroupe(
            String identifiant,
            Incident incident,
            GroupePlateforme groupe,
            String service,
            String action,
            String contexte,
            Instant echeance,
            String creeParUid,
            Instant maintenant) {
        return new Recommandation(identifiant, incident, DestinataireType.GROUPE, groupe, service, null,
                action, contexte, echeance, creeParUid, maintenant);
    }

    public static Recommandation pourEtablissement(
            String identifiant,
            Incident incident,
            String etablissementId,
            String action,
            String contexte,
            Instant echeance,
            String creeParUid,
            Instant maintenant) {
        return new Recommandation(identifiant, incident, DestinataireType.ETABLISSEMENT, null, null, etablissementId,
                action, contexte, echeance, creeParUid, maintenant);
    }

    private Recommandation(
            String identifiant,
            Incident incident,
            DestinataireType destinataireType,
            GroupePlateforme groupe,
            String service,
            String etablissementId,
            String action,
            String contexte,
            Instant echeance,
            String creeParUid,
            Instant maintenant) {
        this.identifiant = identifiant;
        this.incident = incident;
        this.destinataireType = destinataireType;
        this.groupe = groupe;
        this.service = service;
        this.etablissementId = etablissementId;
        this.action = action;
        this.contexte = contexte;
        this.echeance = echeance;
        this.statut = StatutRecommandation.A_FAIRE;
        this.creeLe = maintenant;
        this.creeParUid = creeParUid;
        this.modifieLe = maintenant;
    }

    public Long getId() {
        return id;
    }

    public String getIdentifiant() {
        return identifiant;
    }

    public Incident getIncident() {
        return incident;
    }

    public DestinataireType getDestinataireType() {
        return destinataireType;
    }

    public GroupePlateforme getGroupe() {
        return groupe;
    }

    public String getService() {
        return service;
    }

    public String getEtablissementId() {
        return etablissementId;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getContexte() {
        return contexte;
    }

    public Instant getEcheance() {
        return echeance;
    }

    public void setEcheance(Instant echeance) {
        this.echeance = echeance;
    }

    public StatutRecommandation getStatut() {
        return statut;
    }

    public void setStatut(StatutRecommandation statut) {
        this.statut = statut;
    }

    public Instant getCreeLe() {
        return creeLe;
    }

    public String getCreeParUid() {
        return creeParUid;
    }

    public String getCommentaire() {
        return commentaire;
    }

    public void setCommentaire(String commentaire) {
        this.commentaire = commentaire;
    }

    public String getConfirmeParUid() {
        return confirmeParUid;
    }

    public void setConfirmeParUid(String confirmeParUid) {
        this.confirmeParUid = confirmeParUid;
    }

    public Instant getConfirmeLe() {
        return confirmeLe;
    }

    public void setConfirmeLe(Instant confirmeLe) {
        this.confirmeLe = confirmeLe;
    }

    public Instant getModifieLe() {
        return modifieLe;
    }

    public void setModifieLe(Instant modifieLe) {
        this.modifieLe = modifieLe;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof Recommandation other && Objects.equals(identifiant, other.identifiant));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(identifiant);
    }
}

