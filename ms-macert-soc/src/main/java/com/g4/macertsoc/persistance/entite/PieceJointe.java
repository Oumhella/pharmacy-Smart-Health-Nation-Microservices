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
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * Métadonnées d'une pièce jointe d'incident (§9.8, T23).
 * Le binaire est stocké hors base ; seule la référence {@code cleStockage} et le SHA-256 sont persistés.
 */
@Entity
@Table(name = "piece_jointe")
public class PieceJointe extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "identifiant", nullable = false, unique = true, length = 32)
    private String identifiant;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Column(name = "nom_fichier", nullable = false, length = 255)
    private String nomFichier;

    @Column(name = "type_contenu", nullable = false, length = 120)
    private String typeContenu;

    @Column(name = "extension", nullable = false, length = 16)
    private String extension;

    @Column(name = "taille_octets", nullable = false)
    private long tailleOctets;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "cle_stockage", nullable = false, length = 500)
    private String cleStockage;

    @Column(name = "ajoutee_par_uid", nullable = false, length = 64)
    private String ajouteeParUid;

    @Column(name = "ajoutee_le", nullable = false)
    private Instant ajouteeLe;

    protected PieceJointe() {
    }

    public PieceJointe(
            String identifiant,
            Incident incident,
            String nomFichier,
            String typeContenu,
            String extension,
            long tailleOctets,
            String sha256,
            String cleStockage,
            String ajouteeParUid,
            Instant ajouteeLe) {
        this.identifiant = identifiant;
        this.incident = incident;
        this.nomFichier = nomFichier;
        this.typeContenu = typeContenu;
        this.extension = extension;
        this.tailleOctets = tailleOctets;
        this.sha256 = sha256;
        this.cleStockage = cleStockage;
        this.ajouteeParUid = ajouteeParUid;
        this.ajouteeLe = ajouteeLe;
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

    public String getNomFichier() {
        return nomFichier;
    }

    public String getTypeContenu() {
        return typeContenu;
    }

    public String getExtension() {
        return extension;
    }

    public long getTailleOctets() {
        return tailleOctets;
    }

    public String getSha256() {
        return sha256;
    }

    public String getCleStockage() {
        return cleStockage;
    }

    public String getAjouteeParUid() {
        return ajouteeParUid;
    }

    public Instant getAjouteeLe() {
        return ajouteeLe;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof PieceJointe other && Objects.equals(identifiant, other.identifiant));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(identifiant);
    }
}

