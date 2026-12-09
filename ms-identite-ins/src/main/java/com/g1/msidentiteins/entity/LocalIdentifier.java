package com.g1.msidentiteins.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * A hospital's own patient number (IPP) linked to an INS: one patient has one IPP per établissement.
 * Lets a hospital find the national identity from its local number; moved to the kept identity when
 * duplicates are merged.
 */
@Entity
@Table(
        name = "local_identifier",
        uniqueConstraints = @UniqueConstraint(columnNames = {"establishment_code", "ipp"}))
public class LocalIdentifier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Code of the établissement that issued the IPP (e.g. CHU-RAB-01). */
    @Column(name = "establishment_code", nullable = false, length = 64)
    private String establishmentCode;

    /** The local patient number; unique per établissement. */
    @Column(nullable = false, length = 64)
    private String ipp;

    /** The national identity this IPP belongs to. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    public Long getId() {
        return id;
    }

    public String getEstablishmentCode() {
        return establishmentCode;
    }

    public void setEstablishmentCode(String establishmentCode) {
        this.establishmentCode = establishmentCode;
    }

    public String getIpp() {
        return ipp;
    }

    public void setIpp(String ipp) {
        this.ipp = ipp;
    }

    public Patient getPatient() {
        return patient;
    }

    public void setPatient(Patient patient) {
        this.patient = patient;
    }
}
