package com.g3.msrecherche.dto.projet;

import java.util.List;

/**
 * Page de résultats d'une liste paginée.
 *
 * @param contenu     éléments de la page courante
 * @param page        numéro de page, à partir de 1
 * @param taillePage  nombre d'éléments par page
 * @param total       nombre total d'éléments (toutes pages)
 * @param totalPages  nombre total de pages
 */
public record PageResponse<T>(
        List<T> contenu,
        int page,
        int taillePage,
        long total,
        int totalPages) {
}
