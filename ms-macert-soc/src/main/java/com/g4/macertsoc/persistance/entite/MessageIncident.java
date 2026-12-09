package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.persistance.EntiteVersionnee;
import com.g4.macertsoc.securite.RolePlateforme;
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

/** Message échangé entre un RSSI et un analyste CERT sur un incident (§9.1, T21). */
@Entity
@Table(name = "message")
public class MessageIncident extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Column(name = "auteur_uid", nullable = false, length = 64)
    private String auteurUid;

    @Enumerated(EnumType.STRING)
    @Column(name = "role_auteur", nullable = false, length = 32)
    private RolePlateforme roleAuteur;

    @Column(name = "contenu", nullable = false, length = 4000)
    private String contenu;

    @Column(name = "cree_le", nullable = false)
    private Instant creeLe;

    protected MessageIncident() {
    }

    public MessageIncident(
            Incident incident,
            String auteurUid,
            RolePlateforme roleAuteur,
            String contenu,
            Instant creeLe) {
        this.incident = incident;
        this.auteurUid = auteurUid;
        this.roleAuteur = roleAuteur;
        this.contenu = contenu;
        this.creeLe = creeLe;
    }

    public Long getId() {
        return id;
    }

    public Incident getIncident() {
        return incident;
    }

    public String getAuteurUid() {
        return auteurUid;
    }

    public RolePlateforme getRoleAuteur() {
        return roleAuteur;
    }

    public String getContenu() {
        return contenu;
    }

    public Instant getCreeLe() {
        return creeLe;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof MessageIncident other && id != null && Objects.equals(id, other.id));
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}

