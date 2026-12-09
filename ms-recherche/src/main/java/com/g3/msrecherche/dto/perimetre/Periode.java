package com.g3.msrecherche.dto.perimetre;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

/** Période étudiée, bornes incluses. */
public record Periode(
        @NotNull LocalDate debut,
        @NotNull LocalDate fin) {

    @JsonIgnore
    @AssertTrue(message = "la date de début doit précéder ou égaler la date de fin")
    public boolean isOrdonnee() {
        return debut == null || fin == null || !debut.isAfter(fin);
    }
}
