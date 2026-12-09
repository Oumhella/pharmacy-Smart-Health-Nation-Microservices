package com.g3.msrecherche.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

/** Projet de recherche déposé par un chercheur. */
@Entity
@Table(name = "projet")
public class Projet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String titre;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String description;

    @Column(columnDefinition = "TEXT")
    private String objectif;

    @Column(columnDefinition = "TEXT")
    private String perimetre;

    @Column(name = "chercheur_id", nullable = false, length = 100)
    private String chercheurId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private StatutProjet statut;

    @Column(name = "date_soumission", nullable = false)
    private Instant dateSoumission;

    @Column(name = "date_mise_a_jour", nullable = false)
    private Instant dateMiseAJour;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        dateSoumission = now;
        dateMiseAJour = now;
        if (statut == null) {
            statut = StatutProjet.SOUMIS;
        }
    }

    @PreUpdate
    void onUpdate() {
        dateMiseAJour = Instant.now();
    }

    public Long getId() { return id; }
    public String getTitre() { return titre; }
    public void setTitre(String titre) { this.titre = titre; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getObjectif() { return objectif; }
    public void setObjectif(String objectif) { this.objectif = objectif; }
    public String getPerimetre() { return perimetre; }
    public void setPerimetre(String perimetre) { this.perimetre = perimetre; }
    public String getChercheurId() { return chercheurId; }
    public void setChercheurId(String chercheurId) { this.chercheurId = chercheurId; }
    public StatutProjet getStatut() { return statut; }
    public void setStatut(StatutProjet statut) { this.statut = statut; }
    public Instant getDateSoumission() { return dateSoumission; }
    public Instant getDateMiseAJour() { return dateMiseAJour; }
}
