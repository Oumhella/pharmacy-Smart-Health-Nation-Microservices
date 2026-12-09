package com.g3.msrecherche.controller;

import com.g3.msrecherche.dto.extraction.ExtractionResponse;

import java.util.Map;
import java.util.stream.Collectors;

/**
 * Conversion d'une extraction en CSV (RFC 4180, séparateur virgule, UTF-8 avec BOM pour Excel).
 * Protection contre l'injection de formules : un texte commençant par = + - @ est préfixé d'une apostrophe
 * (les nombres ne sont pas concernés).
 */
final class ExtractionCsv {

    private static final String BOM = "\uFEFF";

    private ExtractionCsv() {
    }

    static String ecrire(ExtractionResponse extraction) {
        StringBuilder csv = new StringBuilder(BOM);
        csv.append(extraction.colonnes().stream().map(ExtractionCsv::cellule).collect(Collectors.joining(",")))
                .append("\r\n");
        for (Map<String, Object> ligne : extraction.lignes()) {
            csv.append(extraction.colonnes().stream()
                            .map(colonne -> cellule(ligne.get(colonne)))
                            .collect(Collectors.joining(",")))
                    .append("\r\n");
        }
        return csv.toString();
    }

    static String cellule(Object valeur) {
        if (valeur == null) {
            return "";
        }
        if (valeur instanceof Number) {
            return valeur.toString();
        }
        String texte = valeur.toString();
        if (!texte.isEmpty() && "=+-@\t\r".indexOf(texte.charAt(0)) >= 0) {
            texte = "'" + texte;
        }
        if (texte.contains(",") || texte.contains("\"") || texte.contains("\n") || texte.contains("\r")) {
            texte = "\"" + texte.replace("\"", "\"\"") + "\"";
        }
        return texte;
    }
}
