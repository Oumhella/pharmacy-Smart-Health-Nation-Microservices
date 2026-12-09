package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.incident.GroupePlateforme;
import com.g4.macertsoc.persistance.EntiteVersionnee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Objects;

/**
 * Référent enregistré dans S3 pour un service (D8, D23, §12.2, T28).
 * Seul l'{@code uid} G1 est stocké ; aucun nom ni donnée personnelle.
 */
@Entity
@Table(name = "referent", uniqueConstraints = @UniqueConstraint(name = "uq_referent_uid_service", columnNames = {"uid", "service"}))
public class Referent extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "uid", nullable = false, length = 64)
    private String uid;

    @Enumerated(EnumType.STRING)
    @Column(name = "groupe", nullable = false, length = 16)
    private GroupePlateforme groupe;

    @Column(name = "service", nullable = false, length = 64)
    private String service;

    @Column(name = "suppleant", nullable = false)
    private boolean suppleant;

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    @Column(name = "cree_par_uid", nullable = false, length = 64)
    private String creeParUid;

    protected Referent() {
    }

    public Referent(
            String uid,
            GroupePlateforme groupe,
            String service,
            boolean suppleant,
            String creeParUid,
            Instant creeLe) {
        this.uid = uid;
        this.groupe = groupe;
        this.service = service;
        this.suppleant = suppleant;
        this.creeParUid = creeParUid;
        this.creeLe = creeLe;
    }

    public Long getId() {
        return id;
    }

    public String getUid() {
        return uid;
    }

    public GroupePlateforme getGroupe() {
        return groupe;
    }

    public String getService() {
        return service;
    }

    public boolean isSuppleant() {
        return suppleant;
    }

    public void setSuppleant(boolean suppleant) {
        this.suppleant = suppleant;
    }

    public Instant getCreeLe() {
        return creeLe;
    }

    public String getCreeParUid() {
        return creeParUid;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof Referent other
                && Objects.equals(uid, other.uid)
                && Objects.equals(service, other.service));
    }

    @Override
    public int hashCode() {
        return Objects.hash(uid, service);
    }
}

