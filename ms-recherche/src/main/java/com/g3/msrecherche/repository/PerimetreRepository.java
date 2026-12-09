package com.g3.msrecherche.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Lecture du périmètre structuré d'un projet (colonne projet.perimetre_structure, JSONB).
 * <p>
 * En SQL pour ne pas toucher à l'entité Projet (Personne 1). Quand le champ sera mappé dans l'entité,
 * cette classe pourra lire l'entité à la place.
 */
@Repository
public class PerimetreRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public PerimetreRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    /**
     * @return le périmètre du projet, ou vide s'il n'est pas renseigné ({@code '{}'})
     * @throws ResourceNotFoundException si le projet n'existe pas
     */
    public Optional<PerimetreRecherche> trouverParProjet(Long projetId) {
        List<String> resultats = jdbc.queryForList(
                "SELECT perimetre_structure::text FROM recherche.projet WHERE id = ?", String.class, projetId);
        if (resultats.isEmpty()) {
            throw new ResourceNotFoundException("Projet " + projetId + " introuvable");
        }
        String json = resultats.get(0);
        if (json == null || json.isBlank() || "{}".equals(json.strip())) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, PerimetreRecherche.class));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Périmètre illisible pour le projet " + projetId, e);
        }
    }

    /** Sérialise un périmètre au format stocké en base (JSON). */
    public String versJson(PerimetreRecherche perimetre) {
        try {
            return objectMapper.writeValueAsString(perimetre);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Périmètre impossible à sérialiser", e);
        }
    }

    /**
     * Enregistre le périmètre structuré d'un projet (colonne {@code perimetre_structure}).
     * Le projet doit déjà exister (créé via JPA) : la colonne JSONB n'est pas mappée dans l'entité.
     *
     * @throws ResourceNotFoundException si aucun projet ne porte cet identifiant
     */
    public void enregistrer(Long projetId, PerimetreRecherche perimetre) {
        int lignes = jdbc.update(
                "UPDATE recherche.projet SET perimetre_structure = ?::jsonb WHERE id = ?",
                versJson(perimetre), projetId);
        if (lignes == 0) {
            throw new ResourceNotFoundException("Projet " + projetId + " introuvable");
        }
    }
}
