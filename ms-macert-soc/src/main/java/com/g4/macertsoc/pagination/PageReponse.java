package com.g4.macertsoc.pagination;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

/**
 * Réponse paginée commune (§8.3) : {@code { "content": [...], "page": 0, "size": 20, "total": 57 }}.
 * {@code page} commence à 0 ; {@code total} est le nombre total d'éléments, toutes pages confondues.
 */
public record PageReponse<T>(List<T> content, int page, int size, long total) {

    public PageReponse {
        content = List.copyOf(content);
    }

    public static <T> PageReponse<T> de(Page<T> page) {
        return new PageReponse<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements());
    }

    /** Convertit les entités de la page en DTO : {@code PageReponse.de(page, IncidentDto::depuis)}. */
    public static <E, T> PageReponse<T> de(Page<E> page, Function<? super E, ? extends T> conversion) {
        List<T> contenu = page.getContent().stream().<T>map(conversion).toList();
        return new PageReponse<>(contenu, page.getNumber(), page.getSize(), page.getTotalElements());
    }
}
