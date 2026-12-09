package com.g4.macertsoc.incident;

import java.util.Locale;

/**
 * Classe de risque d'une IA médicale (§10.4), sur trois niveaux comme S1 et S2 :
 * lue dans S1 ({@code riskClass} : {@code LOW}, {@code MEDIUM}, {@code HIGH}) et transmise à S2 dans M2
 * ({@code classe_risque} : {@code FAIBLE}, {@code MOYEN}, {@code ELEVE}, seules valeurs acceptées par S2).
 */
public enum ClasseRisqueIa {
    FAIBLE,
    MOYEN,
    ELEVE;

    /** Valeur de S1 ({@code LOW}/{@code MEDIUM}/{@code HIGH}) ou déjà en français ; {@code null} si inconnue. */
    public static ClasseRisqueIa depuis(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        return switch (valeur.trim().toUpperCase(Locale.ROOT)) {
            case "LOW", "FAIBLE" -> FAIBLE;
            case "MEDIUM", "MOYEN" -> MOYEN;
            case "HIGH", "ELEVE", "ÉLEVÉ" -> ELEVE;
            default -> null;
        };
    }
}
