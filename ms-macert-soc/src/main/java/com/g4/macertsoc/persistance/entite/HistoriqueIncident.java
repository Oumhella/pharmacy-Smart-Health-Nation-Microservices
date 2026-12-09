package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.persistance.EntiteVersionnee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.Objects;

/**
 * Entrée d'historique non modifiable d'un incident (§9.8, §16, T8).
 * <p>
 * Toute modification ou suppression applicative est interdite ({@link Immutable}, pas de setters,
 * garde {@link PreUpdate}/{@link PreRemove}). Les entrées {@code interne = true} sont masquées au RSSI.
 */
@Entity
@Immutable
@Table(name = "historique")
public class HistoriqueIncident extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false, updatable = false)
    private Incident incident;

    @Column(name = "date_action", nullable = false, updatable = false)
    private Instant dateAction;

    @Column(name = "auteur", nullable = false, updatable = false, length = 120)
    private String auteur;

    @Column(name = "libelle", nullable = false, updatable = false, length = 500)
    private String libelle;

    @Column(name = "automatique", nullable = false, updatable = false)
    private boolean automatique;

    @Column(name = "interne", nullable = false, updatable = false)
    private boolean interne;

    protected HistoriqueIncident() {
    }

    public HistoriqueIncident(
            Incident incident,
            Instant dateAction,
            String auteur,
            String libelle,
            boolean automatique,
            boolean interne) {
        this.incident = incident;
        this.dateAction = dateAction;
        this.auteur = auteur;
        this.libelle = libelle;
        this.automatique = automatique;
        this.interne = interne;
    }

    @PreUpdate
    @PreRemove
    void interdireModification() {
        throw new UnsupportedOperationException("L'historique d'un incident est non modifiable.");
    }

    public Long getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public Instant getDateAction() {
        return dateAction;
    }

    public String getAuteur() {
        return auteur;
    }

    public String getLibelle() {
        return libelle;
    }

    public boolean isAutomatique() {
        return automatique;
    }

    public boolean isInterne() {
        return interne;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof HistoriqueIncident other && id != null && Objects.equals(id, other.id));
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

