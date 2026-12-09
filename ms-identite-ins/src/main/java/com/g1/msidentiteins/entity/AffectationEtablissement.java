package com.g1.msidentiteins.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Link between an account, one of its roles, and an établissement (hospital) it works for. Shared by
 * {@link Role#MEDECIN}, {@link Role#DECLARANT_HOPITAL} and {@link Role#RECEPTIONNISTE}: one account,
 * several établissements, no duplicate accounts. The établissement is owned by another service, so
 * only its identifier is stored (no foreign key). Role rules are enforced by the service layer.
 */
@Entity
@Table(name = "affectation_etablissement",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "role", "etablissement_id"}))
public class AffectationEtablissement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** The role of the account this affectation is for (rules differ per role). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private Role role;

    /** Identifier of the établissement (owned by another service, e.g. CHU-RAB-01); unique per account and role. */
    @Column(name = "etablissement_id", nullable = false, length = 64)
    private String etablissementId;

    /** Free text for MEDECIN, a {@link ServiceHospitalier} name for DECLARANT_HOPITAL, optional for RECEPTIONNISTE. */
    @Column(name = "service_affectation", length = 120)
    private String serviceAffectation;

    /** ACTIVE affectations are the établissements the account may work for (token claim {@code etablissements}). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private StatutAffectation statut;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public String getEtablissementId() {
        return etablissementId;
    }

    public void setEtablissementId(String etablissementId) {
        this.etablissementId = etablissementId;
    }

    public String getServiceAffectation() {
        return serviceAffectation;
    }

    public void setServiceAffectation(String serviceAffectation) {
        this.serviceAffectation = serviceAffectation;
    }

    public StatutAffectation getStatut() {
        return statut;
    }

    public void setStatut(StatutAffectation statut) {
        this.statut = statut;
    }
}
