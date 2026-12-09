package com.g4.macertsoc.pagination;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.erreur.ErreurApi.DetailChamp;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.ArrayList;
import java.util.List;

/**
 * Lecture et contrôle des paramètres {@code ?page=&size=} (§8.3).
 * Contrairement au comportement par défaut de Spring (qui corrige en silence), une valeur hors bornes
 * renvoie {@code 400 VALIDATION_ERROR} : l'appelant sait ce qu'il reçoit.
 * <pre>
 * &#64;GetMapping
 * PageReponse&lt;IncidentDto&gt; lister(&#64;RequestParam(required = false) Integer page,
 *                                  &#64;RequestParam(required = false) Integer size) {
 *     Pageable p = Pagination.requete(page, size, Sort.by("dateDeclaration").descending());
 *     return PageReponse.de(repository.findAll(p), IncidentDto::depuis);
 * }
 * </pre>
 */
public final class Pagination {

    public static final int TAILLE_PAR_DEFAUT = 20;
    public static final int TAILLE_MAX = 100;

    private Pagination() {
    }

    public static PageRequest requete(Integer page, Integer size) {
        return requete(page, size, Sort.unsorted());
    }

    public static PageRequest requete(Integer page, Integer size, Sort tri) {
        int p = page == null ? 0 : page;
        int s = size == null ? TAILLE_PAR_DEFAUT : size;
        List<DetailChamp> erreurs = new ArrayList<>();
        if (p < 0) {
            erreurs.add(new DetailChamp("page", "Doit être supérieur ou égal à 0."));
        }
        if (s < 1 || s > TAILLE_MAX) {
            erreurs.add(new DetailChamp("size", "Doit être compris entre 1 et " + TAILLE_MAX + "."));
        }
        if (!erreurs.isEmpty()) {
            throw new ApiException(CodeErreur.VALIDATION_ERROR, "Paramètres de pagination invalides.", erreurs);
        }
        return PageRequest.of(p, s, tri == null ? Sort.unsorted() : tri);
    }
}
