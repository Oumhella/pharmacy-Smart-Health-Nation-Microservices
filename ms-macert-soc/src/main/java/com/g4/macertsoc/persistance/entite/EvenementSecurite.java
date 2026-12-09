package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.TypeEvenement;
import com.g4.macertsoc.persistance.ConvertisseurListeChainesJson;
import com.g4.macertsoc.persistance.EntiteVersionnee;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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
import java.util.List;
import java.util.Objects;

/**
 * Alerte de sécurité reçue sur la porte commune {@code POST /evenements} (§11).
 * Toujours rattachée à un {@link Incident} (jamais orpheline, §9.8).
 */
@Entity
@Table(name = "evenement")
public class EvenementSecurite extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "evenement_id", nullable = false, unique = true, length = 32)
    private String evenementId;

    @Column(name = "source", nullable = false, length = 64)
    private String source;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 64)
    private TypeEvenement type;

    @Enumerated(EnumType.STRING)
    @Column(name = "gravite_estimee", nullable = false, length = 20)
    private Gravite graviteEstimee;

    @Column(name = "date_detection", nullable = false)
    private Instant dateDetection;

    @Column(name = "recu_le", nullable = false)
    private Instant recuLe;

    @Column(name = "compte_uid", length = 64)
    private String compteUid;

    @Column(name = "etablissement_id", length = 64)
    private String etablissementId;

    @Column(name = "cible", nullable = false, length = 200)
    private String cible;

    @Column(name = "description", nullable = false, length = 1000)
    private String description;

    @Convert(converter = ConvertisseurListeChainesJson.class)
    @Column(name = "references_json", nullable = false, length = 4000)
    private List<String> references = List.of();

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Column(name = "regroupe", nullable = false)
    private boolean regroupe;

    protected EvenementSecurite() {
    }

    public EvenementSecurite(
            String evenementId,
            String source,
            TypeEvenement type,
            Gravite graviteEstimee,
            Instant dateDetection,
            Instant recuLe,
            String compteUid,
            String etablissementId,
            String cible,
            String description,
            List<String> references,
            Incident incident,
            boolean regroupe) {
        this.evenementId = evenementId;
        this.source = source;
        this.type = type;
        this.graviteEstimee = graviteEstimee;
        this.dateDetection = dateDetection;
        this.recuLe = recuLe;
        this.compteUid = compteUid;
        this.etablissementId = etablissementId;
        this.cible = cible;
        this.description = description;
        this.references = references == null ? List.of() : List.copyOf(references);
        this.incident = incident;
        this.regroupe = regroupe;
    }

    public Long getId() {
        return id;
    }

    public String getEvenementId() {
        return evenementId;
    }

    public String getSource() {
        return source;
    }

    public TypeEvenement getType() {
        return type;
    }

    public Gravite getGraviteEstimee() {
        return graviteEstimee;
    }

    public Instant getDateDetection() {
        return dateDetection;
    }

    public Instant getRecuLe() {
        return recuLe;
    }

    public String getCompteUid() {
        return compteUid;
    }

    public String getEtablissementId() {
        return etablissementId;
    }

    public String getCible() {
        return cible;
    }

    public String getDescription() {
        return description;
    }

    public List<String> getReferences() {
        return references;
    }

    public Incident getIncident() {
        return incident;
    }

    public void setIncident(Incident incident) {
        this.incident = incident;
    }

    public boolean isRegroupe() {
        return regroupe;
    }

    public void setRegroupe(boolean regroupe) {
        this.regroupe = regroupe;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof EvenementSecurite other && Objects.equals(evenementId, other.evenementId));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(evenementId);
    }
}

