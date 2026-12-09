package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.OrigineIncident;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.StatutNotificationM2;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.persistance.EntiteVersionnee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * Incident de cybersécurité en santé (§9, §18).
 * Aucune identité de patient ni donnée de santé (D16, loi 09-08).
 */
@Entity
@Table(name = "incident")
public class Incident extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "numero", nullable = false, unique = true, length = 32)
    private String numero;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 40)
    private TypeIncident type;

    @Column(name = "titre", nullable = false, length = 200)
    private String titre;

    @Column(name = "description", nullable = false, length = 4000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "gravite", nullable = false, length = 20)
    private Gravite gravite;

    @Enumerated(EnumType.STRING)
    @Column(name = "gravite_estimee", nullable = false, length = 20)
    private Gravite graviteEstimee;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut", nullable = false, length = 32)
    private StatutIncident statut;

    @Column(name = "etablissement_id", length = 64)
    private String etablissementId;

    @Enumerated(EnumType.STRING)
    @Column(name = "origine", nullable = false, length = 20)
    private OrigineIncident origine;

    @Column(name = "declarant_uid", length = 64)
    private String declarantUid;

    @Column(name = "date_detection", nullable = false)
    private Instant dateDetection;

    @Column(name = "date_declaration", nullable = false)
    private Instant dateDeclaration;

    @Column(name = "echeance_qualification", nullable = false)
    private Instant echeanceQualification;

    @Column(name = "en_retard", nullable = false)
    private boolean enRetard;

    @Column(name = "date_qualification")
    private Instant dateQualification;

    @Column(name = "analyste_uid", length = 64)
    private String analysteUid;

    @Column(name = "ia_id", length = 64)
    private String iaId;

    @Column(name = "certificat_id", length = 64)
    private String certificatId;

    @Column(name = "perimetre", length = 500)
    private String perimetre;

    @Column(name = "compte_uid", length = 64)
    private String compteUid;

    @Column(name = "cible", length = 200)
    private String cible;

    @Column(name = "justification", length = 2000)
    private String justification;

    @Enumerated(EnumType.STRING)
    @Column(name = "statut_notification_m2", nullable = false, length = 32)
    private StatutNotificationM2 statutNotificationM2 = StatutNotificationM2.NON_APPLICABLE;

    @Column(name = "cause_racine", length = 2000)
    private String causeRacine;

    @Column(name = "mesures", length = 2000)
    private String mesures;

    @Column(name = "lecons", length = 2000)
    private String lecons;

    @Column(name = "notification_cndp")
    private Boolean notificationCndp;

    @Column(name = "signalement_macert_national")
    private Boolean signalementMacertNational;

    @Column(name = "date_cloture")
    private Instant dateCloture;

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    @Column(name = "modifie_le", nullable = false)
    private Instant modifieLe;

    protected Incident() {
    }

    public Incident(
            String numero,
            TypeIncident type,
            String titre,
            String description,
            Gravite graviteEstimee,
            OrigineIncident origine,
            String etablissementId,
            String declarantUid,
            Instant dateDetection,
            Instant dateDeclaration,
            Instant echeanceQualification,
            Instant maintenant) {
        this.numero = numero;
        this.type = type;
        this.titre = titre;
        this.description = description;
        this.gravite = graviteEstimee;
        this.graviteEstimee = graviteEstimee;
        this.statut = StatutIncident.DECLARE;
        this.origine = origine;
        this.etablissementId = etablissementId;
        this.declarantUid = declarantUid;
        this.dateDetection = dateDetection;
        this.dateDeclaration = dateDeclaration;
        this.echeanceQualification = echeanceQualification;
        this.enRetard = false;
        this.statutNotificationM2 = StatutNotificationM2.NON_APPLICABLE;
        this.creeLe = maintenant;
        this.modifieLe = maintenant;
    }

    public Long getId() {
        return id;
    }

    public String getNumero() {
        return numero;
    }

    public TypeIncident getType() {
        return type;
    }

    public void setType(TypeIncident type) {
        this.type = type;
    }

    public String getTitre() {
        return titre;
    }

    public void setTitre(String titre) {
        this.titre = titre;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Gravite getGravite() {
        return gravite;
    }

    public void setGravite(Gravite gravite) {
        this.gravite = gravite;
    }

    public Gravite getGraviteEstimee() {
        return graviteEstimee;
    }

    public StatutIncident getStatut() {
        return statut;
    }

    public void setStatut(StatutIncident statut) {
        this.statut = statut;
    }

    public String getEtablissementId() {
        return etablissementId;
    }

    public void setEtablissementId(String etablissementId) {
        this.etablissementId = etablissementId;
    }

    public OrigineIncident getOrigine() {
        return origine;
    }

    public String getDeclarantUid() {
        return declarantUid;
    }

    public Instant getDateDetection() {
        return dateDetection;
    }

    public Instant getDateDeclaration() {
        return dateDeclaration;
    }

    public Instant getEcheanceQualification() {
        return echeanceQualification;
    }

    public boolean isEnRetard() {
        return enRetard;
    }

    public void setEnRetard(boolean enRetard) {
        this.enRetard = enRetard;
    }

    public Instant getDateQualification() {
        return dateQualification;
    }

    public void setDateQualification(Instant dateQualification) {
        this.dateQualification = dateQualification;
    }

    public String getAnalysteUid() {
        return analysteUid;
    }

    public void setAnalysteUid(String analysteUid) {
        this.analysteUid = analysteUid;
    }

    public String getIaId() {
        return iaId;
    }

    public void setIaId(String iaId) {
        this.iaId = iaId;
    }

    public String getCertificatId() {
        return certificatId;
    }

    public void setCertificatId(String certificatId) {
        this.certificatId = certificatId;
    }

    public String getPerimetre() {
        return perimetre;
    }

    public void setPerimetre(String perimetre) {
        this.perimetre = perimetre;
    }

    public String getCompteUid() {
        return compteUid;
    }

    public void setCompteUid(String compteUid) {
        this.compteUid = compteUid;
    }

    public String getCible() {
        return cible;
    }

    public void setCible(String cible) {
        this.cible = cible;
    }

    public String getJustification() {
        return justification;
    }

    public void setJustification(String justification) {
        this.justification = justification;
    }

    public StatutNotificationM2 getStatutNotificationM2() {
        return statutNotificationM2;
    }

    public void setStatutNotificationM2(StatutNotificationM2 statutNotificationM2) {
        this.statutNotificationM2 = statutNotificationM2;
    }

    public String getCauseRacine() {
        return causeRacine;
    }

    public void setCauseRacine(String causeRacine) {
        this.causeRacine = causeRacine;
    }

    public String getMesures() {
        return mesures;
    }

    public void setMesures(String mesures) {
        this.mesures = mesures;
    }

    public String getLecons() {
        return lecons;
    }

    public void setLecons(String lecons) {
        this.lecons = lecons;
    }

    public Boolean getNotificationCndp() {
        return notificationCndp;
    }

    public void setNotificationCndp(Boolean notificationCndp) {
        this.notificationCndp = notificationCndp;
    }

    public Boolean getSignalementMacertNational() {
        return signalementMacertNational;
    }

    public void setSignalementMacertNational(Boolean signalementMacertNational) {
        this.signalementMacertNational = signalementMacertNational;
    }

    public Instant getDateCloture() {
        return dateCloture;
    }

    public void setDateCloture(Instant dateCloture) {
        this.dateCloture = dateCloture;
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
        return this == o || (o instanceof Incident other && Objects.equals(numero, other.numero));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(numero);
    }
}

