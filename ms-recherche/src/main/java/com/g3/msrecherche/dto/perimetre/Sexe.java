package com.g3.msrecherche.dto.perimetre;

/** Sexe du patient, avec son concept OMOP (colonne gender_concept_id). */
public enum Sexe {
    HOMME(8507),
    FEMME(8532);

    private final int conceptId;

    Sexe(int conceptId) {
        this.conceptId = conceptId;
    }

    public int conceptId() {
        return conceptId;
    }
}
