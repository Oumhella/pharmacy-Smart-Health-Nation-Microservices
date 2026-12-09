package com.g3.msrecherche.entity;

import com.g3.msrecherche.dto.perimetre.Domaine;
import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** Extraction de données réalisée par un chercheur : qui, quand, quel domaine, combien de lignes, quel périmètre. */
@Entity
@Table(name = "extraction")
public class Extraction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "projet_id", nullable = false)
    private Long projetId;

    @Column(name = "chercheur_id", nullable = false, length = 100)
    private String chercheurId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Domaine domaine;

    @Column(name = "nb_lignes", nullable = false)
    private int nbLignes;

    @Column(nullable = false)
    private boolean tronquee;

    /** Copie du périmètre appliqué (preuve, même si le projet évoluait ensuite). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private PerimetreRecherche perimetre;

    @Column(name = "date_extraction", nullable = false)
    private Instant dateExtraction;

    @PrePersist
    void onCreate() {
        dateExtraction = Instant.now();
    }

    public Long getId() { return id; }
    public Long getProjetId() { return projetId; }
    public void setProjetId(Long projetId) { this.projetId = projetId; }
    public String getChercheurId() { return chercheurId; }
    public void setChercheurId(String chercheurId) { this.chercheurId = chercheurId; }
    public Domaine getDomaine() { return domaine; }
    public void setDomaine(Domaine domaine) { this.domaine = domaine; }
    public int getNbLignes() { return nbLignes; }
    public void setNbLignes(int nbLignes) { this.nbLignes = nbLignes; }
    public boolean isTronquee() { return tronquee; }
    public void setTronquee(boolean tronquee) { this.tronquee = tronquee; }
    public PerimetreRecherche getPerimetre() { return perimetre; }
    public void setPerimetre(PerimetreRecherche perimetre) { this.perimetre = perimetre; }
    public Instant getDateExtraction() { return dateExtraction; }
}
