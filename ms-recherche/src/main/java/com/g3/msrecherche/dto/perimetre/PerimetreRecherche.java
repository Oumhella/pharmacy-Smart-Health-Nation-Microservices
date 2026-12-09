package com.g3.msrecherche.dto.perimetre;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Périmètre structuré d'un projet de recherche (colonne projet.perimetre_structure, JSONB).
 * <p>
 * Saisi par le chercheur au dépôt (Personne 1), validé par le comité, puis appliqué tel quel à l'entrepôt
 * pour les statistiques et l'extraction. Aucun champ libre : chaque valeur vient d'une liste fermée
 * ou respecte un format contrôlé, ce qui empêche toute injection dans les requêtes.
 * <p>
 * Listes facultatives vides = pas de filtre. Codes au format de l'entrepôt : {@code système|code}.
 */
public record PerimetreRecherche(
        @NotEmpty(message = "au moins une région")
        Set<@NotNull Region> regions,

        @NotNull @Valid
        Periode periode,

        Set<@NotNull Sexe> sexes,

        Set<@NotNull String> tranchesAge,

        @Size(max = MAX_CODES)
        Set<@NotNull @Pattern(regexp = SNOMED, message = "code SNOMED attendu : " + PREFIXE_SNOMED + "<code>") String> diagnostics,

        @Size(max = MAX_CODES)
        Set<@NotNull @Pattern(regexp = LOINC, message = "code LOINC attendu : " + PREFIXE_LOINC + "<code>") String> mesures,

        @Size(max = MAX_CODES)
        Set<@NotNull @Pattern(regexp = RXNORM, message = "code RxNorm attendu : " + PREFIXE_RXNORM + "<code>") String> medicaments,

        @NotEmpty(message = "au moins un domaine")
        Set<@NotNull Domaine> domaines) {

    public static final int MAX_CODES = 50;

    public static final String PREFIXE_SNOMED = "http://snomed.info/sct|";
    public static final String PREFIXE_LOINC = "http://loinc.org|";
    public static final String PREFIXE_RXNORM = "http://www.nlm.nih.gov/research/umls/rxnorm|";

    static final String SNOMED = "^http://snomed\\.info/sct\\|\\d{6,18}$";
    static final String LOINC = "^http://loinc\\.org\\|\\d{1,7}-\\d$";
    static final String RXNORM = "^http://www\\.nlm\\.nih\\.gov/research/umls/rxnorm\\|\\d{1,10}$";

    /** Tranches d'âge de l'entrepôt : 0-4, 5-9, …, 80-84, 85+. */
    public static final Set<String> TRANCHES_AGE = Stream.concat(
                    IntStream.rangeClosed(0, 16).mapToObj(i -> (i * 5) + "-" + (i * 5 + 4)),
                    Stream.of("85+"))
            .collect(Collectors.toCollection(LinkedHashSet::new));

    /** Les listes absentes du JSON deviennent des listes vides (= pas de filtre). */
    public PerimetreRecherche {
        regions = copie(regions);
        sexes = copie(sexes);
        tranchesAge = copie(tranchesAge);
        diagnostics = copie(diagnostics);
        mesures = copie(mesures);
        medicaments = copie(medicaments);
        domaines = copie(domaines);
    }

    @JsonIgnore
    @AssertTrue(message = "tranche d'âge inconnue (valeurs : 0-4, 5-9, …, 80-84, 85+)")
    public boolean isTranchesAgeValides() {
        return TRANCHES_AGE.containsAll(tranchesAge);
    }

    /** Vrai si le périmètre filtre sur au moins un code (diagnostic, mesure ou médicament). */
    @JsonIgnore
    public boolean filtreSurCodes() {
        return !diagnostics.isEmpty() || !mesures.isEmpty() || !medicaments.isEmpty();
    }

    private static <T> Set<T> copie(Set<T> valeurs) {
        // LinkedHashSet : garde l'ordre de saisie et accepte un null (rejeté ensuite par @NotNull)
        return valeurs == null ? Set.of() : java.util.Collections.unmodifiableSet(new LinkedHashSet<>(valeurs));
    }
}
