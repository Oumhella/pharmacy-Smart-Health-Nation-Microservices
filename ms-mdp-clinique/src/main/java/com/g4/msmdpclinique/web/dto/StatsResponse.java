package com.g4.msmdpclinique.web.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/** G3's fixed supervision envelope (conventions.md §5). Operational counts only, never PII. */
public record StatsResponse(
        String source,
        @JsonProperty("genere_le") Instant genereLe,
        List<Element> elements) {

    public record Element(String code, String libelle, Donnees donnees) {
    }

    public record Donnees(long valeur) {
    }
}
