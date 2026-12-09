package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.persistance.AccesM4;
import com.g4.macertsoc.persistance.ConvertisseurAccesM4Json;
import com.g4.macertsoc.persistance.EntiteVersionnee;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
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
 * Enquête M4 lancée par un analyste CERT auprès de S4 ({@code ms-mdp-clinique}) (§9.4, §10.3, T22).
 * Conservation limitée à 1 an après la clôture de l'incident (§16, T34).
 */
@Entity
@Table(name = "audit_m4")
public class AuditM4 extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "audit_id", nullable = false, unique = true, length = 32)
    private String auditId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @Column(name = "compte_uid", nullable = false, length = 64)
    private String compteUid;

    @Column(name = "debut", nullable = false)
    private Instant debut;

    @Column(name = "fin", nullable = false)
    private Instant fin;

    @Column(name = "motif", nullable = false, length = 1000)
    private String motif;

    @Column(name = "lance_par_uid", nullable = false, length = 64)
    private String lanceParUid;

    @Column(name = "lance_le", nullable = false)
    private Instant lanceLe;

    @Column(name = "nb_resultats", nullable = false)
    private int nbResultats;

    @Convert(converter = ConvertisseurAccesM4Json.class)
    @Column(name = "acces_json", nullable = false, columnDefinition = "TEXT")
    private List<AccesM4> acces = List.of();

    protected AuditM4() {
    }

    public AuditM4(
            String auditId,
            Incident incident,
            String compteUid,
            Instant debut,
            Instant fin,
            String motif,
            String lanceParUid,
            Instant lanceLe,
            List<AccesM4> acces) {
        this.auditId = auditId;
        this.incident = incident;
        this.compteUid = compteUid;
        this.debut = debut;
        this.fin = fin;
        this.motif = motif;
        this.lanceParUid = lanceParUid;
        this.lanceLe = lanceLe;
        this.acces = acces == null ? List.of() : List.copyOf(acces);
        this.nbResultats = this.acces.size();
    }

    public Long getId() {
        return id;
    }

    public String getAuditId() {
        return auditId;
    }

    public Incident getIncident() {
        return incident;
    }

    public String getCompteUid() {
        return compteUid;
    }

    public Instant getDebut() {
        return debut;
    }

    public Instant getFin() {
        return fin;
    }

    public String getMotif() {
        return motif;
    }

    public String getLanceParUid() {
        return lanceParUid;
    }

    public Instant getLanceLe() {
        return lanceLe;
    }

    public int getNbResultats() {
        return nbResultats;
    }

    public List<AccesM4> getAcces() {
        return acces;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof AuditM4 other && Objects.equals(auditId, other.auditId));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(auditId);
    }
}

