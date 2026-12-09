package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.persistance.EntiteVersionnee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Objects;

/**
 * Enregistrement d'idempotence pour les requêtes {@code POST} (§8.5, D15, T4).
 * Clé logique : {@code (appelantSub, cle)}, conservée 7 jours.
 */
@Entity
@Table(name = "cle_idempotence", uniqueConstraints = @UniqueConstraint(name = "uq_cle_idempotence_sub_cle", columnNames = {"appelant_sub", "cle"}))
public class CleIdempotence extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "appelant_sub", nullable = false, length = 120)
    private String appelantSub;

    @Column(name = "cle", nullable = false, length = 128)
    private String cle;

    @Column(name = "methode_http", nullable = false, length = 10)
    private String methodeHttp;

    @Column(name = "chemin", nullable = false, length = 255)
    private String chemin;

    @Column(name = "empreinte_requete", nullable = false, length = 64)
    private String empreinteRequete;

    @Column(name = "statut_reponse", nullable = false)
    private int statutReponse;

    @Column(name = "corps_reponse", columnDefinition = "TEXT")
    private String corpsReponse;

    @Column(name = "type_contenu_reponse", nullable = false, length = 100)
    private String typeContenuReponse;

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    @Column(name = "expire_le", nullable = false)
    private Instant expireLe;

    protected CleIdempotence() {
    }

    public CleIdempotence(
            String appelantSub,
            String cle,
            String methodeHttp,
            String chemin,
            String empreinteRequete,
            int statutReponse,
            String corpsReponse,
            String typeContenuReponse,
            Instant creeLe,
            Instant expireLe) {
        this.appelantSub = appelantSub;
        this.cle = cle;
        this.methodeHttp = methodeHttp;
        this.chemin = chemin;
        this.empreinteRequete = empreinteRequete;
        this.statutReponse = statutReponse;
        this.corpsReponse = corpsReponse;
        this.typeContenuReponse = typeContenuReponse;
        this.creeLe = creeLe;
        this.expireLe = expireLe;
    }

    public Long getId() {
        return id;
    }

    public String getAppelantSub() {
        return appelantSub;
    }

    public String getCle() {
        return cle;
    }

    public String getMethodeHttp() {
        return methodeHttp;
    }

    public String getChemin() {
        return chemin;
    }

    public String getEmpreinteRequete() {
        return empreinteRequete;
    }

    public int getStatutReponse() {
        return statutReponse;
    }

    public String getCorpsReponse() {
        return corpsReponse;
    }

    public String getTypeContenuReponse() {
        return typeContenuReponse;
    }

    public Instant getCreeLe() {
        return creeLe;
    }

    public Instant getExpireLe() {
        return expireLe;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof CleIdempotence other
                && Objects.equals(appelantSub, other.appelantSub)
                && Objects.equals(cle, other.cle));
    }

    @Override
    public int hashCode() {
        return Objects.hash(appelantSub, cle);
    }
}

