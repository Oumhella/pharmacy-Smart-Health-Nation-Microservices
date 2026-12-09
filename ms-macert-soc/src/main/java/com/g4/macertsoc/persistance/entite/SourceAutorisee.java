package com.g4.macertsoc.persistance.entite;

import com.g4.macertsoc.incident.GroupePlateforme;
import com.g4.macertsoc.incident.TypeEvenement;
import com.g4.macertsoc.persistance.EntiteVersionnee;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Source autorisée sur la porte commune {@code POST /evenements} (§11.4, T10, T28).
 */
@Entity
@Table(name = "source")
public class SourceAutorisee extends EntiteVersionnee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "service", nullable = false, unique = true, length = 64)
    private String service;

    @Enumerated(EnumType.STRING)
    @Column(name = "groupe", nullable = false, length = 16)
    private GroupePlateforme groupe;

    @Column(name = "active", nullable = false)
    private boolean active;

    @Column(name = "types_autorises", nullable = false, length = 500)
    private String typesAutorises;

    @Column(name = "derniere_alerte")
    private Instant derniereAlerte;

    @Column(name = "modifie_le", nullable = false)
    private Instant modifieLe;

    protected SourceAutorisee() {
    }

    public SourceAutorisee(
            String service,
            GroupePlateforme groupe,
            boolean active,
            Set<TypeEvenement> typesAutorises,
            Instant modifieLe) {
        this.service = service;
        this.groupe = groupe;
        this.active = active;
        this.typesAutorises = typesAutorises.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
        this.modifieLe = modifieLe;
    }

    /** Retourne l'ensemble des types d'événements autorisés pour cette source (§11.4). */
    public Set<TypeEvenement> typesAutorises() {
        if (typesAutorises == null || typesAutorises.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(typesAutorises.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(TypeEvenement::valueOf)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(TypeEvenement.class)));
    }

    public boolean autorise(TypeEvenement type) {
        return type != null && typesAutorises().contains(type);
    }

    public Long getId() {
        return id;
    }

    public String getService() {
        return service;
    }

    public GroupePlateforme getGroupe() {
        return groupe;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    /** T28 : l'administrateur change les types autorisés de la source (§11.4). */
    public void setTypesAutorises(Set<TypeEvenement> types) {
        this.typesAutorises = types.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
    }

    public String getTypesAutorisesBrut() {
        return typesAutorises;
    }

    public Instant getDerniereAlerte() {
        return derniereAlerte;
    }

    public void setDerniereAlerte(Instant derniereAlerte) {
        this.derniereAlerte = derniereAlerte;
    }

    public Instant getModifieLe() {
        return modifieLe;
    }

    public void setModifieLe(Instant modifieLe) {
        this.modifieLe = modifieLe;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || (o instanceof SourceAutorisee other && Objects.equals(service, other.service));
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(service);
    }
}

