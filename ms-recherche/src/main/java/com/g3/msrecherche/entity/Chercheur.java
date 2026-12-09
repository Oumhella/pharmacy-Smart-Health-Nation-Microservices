package com.g3.msrecherche.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Profil professionnel du chercheur dans ms-recherche.
 * <p>
 * La clé primaire est le claim {@code uid} du JWT INS : on ne stocke ni le nom,
 * ni l'e-mail, ni le mot de passe (ces données appartiennent à ms-identite-ins).
 */
@Entity
@Table(name = "chercheur", schema = "recherche")
public class Chercheur {

    /** Identifiant unique = claim {@code uid} du JWT INS. */
    @Id
    @Column(name = "uid", length = 100, nullable = false, updatable = false)
    private String uid;

    @Column(name = "organisme", length = 255, nullable = false)
    private String organisme;

    @Column(name = "fonction", length = 255, nullable = false)
    private String fonction;

    @Column(name = "specialite", length = 255)
    private String specialite;

    @Column(name = "diplome", length = 255)
    private String diplome;

    @Column(name = "orcid", length = 50)
    private String orcid;

    @Column(name = "telephone", length = 30)
    private String telephone;

    @Column(name = "lien_publications", length = 500)
    private String lienPublications;

    @Column(name = "justificatif_nom", length = 255)
    private String justificatifNom;

    @Column(name = "justificatif_chemin", length = 500)
    private String justificatifChemin;

    @Column(name = "date_creation", nullable = false, updatable = false)
    private Instant dateCreation;

    @Column(name = "date_mise_a_jour", nullable = false)
    private Instant dateMiseAJour;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        dateCreation = now;
        dateMiseAJour = now;
    }

    @PreUpdate
    void onUpdate() {
        dateMiseAJour = Instant.now();
    }

    public String getUid() { return uid; }
    public void setUid(String uid) { this.uid = uid; }
    public String getOrganisme() { return organisme; }
    public void setOrganisme(String organisme) { this.organisme = organisme; }
    public String getFonction() { return fonction; }
    public void setFonction(String fonction) { this.fonction = fonction; }
    public String getSpecialite() { return specialite; }
    public void setSpecialite(String specialite) { this.specialite = specialite; }
    public String getDiplome() { return diplome; }
    public void setDiplome(String diplome) { this.diplome = diplome; }
    public String getOrcid() { return orcid; }
    public void setOrcid(String orcid) { this.orcid = orcid; }
    public String getTelephone() { return telephone; }
    public void setTelephone(String telephone) { this.telephone = telephone; }
    public String getLienPublications() { return lienPublications; }
    public void setLienPublications(String lienPublications) { this.lienPublications = lienPublications; }
    public String getJustificatifNom() { return justificatifNom; }
    public void setJustificatifNom(String justificatifNom) { this.justificatifNom = justificatifNom; }
    public String getJustificatifChemin() { return justificatifChemin; }
    public void setJustificatifChemin(String justificatifChemin) { this.justificatifChemin = justificatifChemin; }
    public Instant getDateCreation() { return dateCreation; }
    public Instant getDateMiseAJour() { return dateMiseAJour; }
}
