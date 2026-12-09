package com.g3.msrecherche.service;

import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.entity.Projet;
import com.g3.msrecherche.exception.BusinessException;
import com.g3.msrecherche.exception.ResourceNotFoundException;
import com.g3.msrecherche.repository.PerimetreRepository;
import com.g3.msrecherche.repository.ProjetRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * Contrôles communs avant tout accès à l'entrepôt pour un projet : existence, propriétaire, périmètre renseigné.
 */
@Component
public class AccesProjet {

    private final ProjetRepository projetRepository;
    private final PerimetreRepository perimetreRepository;

    public AccesProjet(ProjetRepository projetRepository, PerimetreRepository perimetreRepository) {
        this.projetRepository = projetRepository;
        this.perimetreRepository = perimetreRepository;
    }

    /** Projet et périmètre validés pour un accès à l'entrepôt. */
    public record ProjetAutorise(Projet projet, PerimetreRecherche perimetre) {
    }

    /**
     * @param utilisateurId  "sub" du JWT
     * @param membreComite   vrai si l'utilisateur a le rôle COMITE_RECHERCHE (accès à tous les projets)
     * @throws ResourceNotFoundException si le projet n'existe pas (404)
     * @throws AccessDeniedException     si un chercheur demande le projet d'un autre (403)
     * @throws BusinessException         si le périmètre structuré n'est pas renseigné (409)
     */
    public ProjetAutorise verifier(Long projetId, String utilisateurId, boolean membreComite) {
        Projet projet = verifierProjet(projetId, utilisateurId, membreComite);
        PerimetreRecherche perimetre = perimetreRepository.trouverParProjet(projetId)
                .orElseThrow(() -> new BusinessException(
                        "Le périmètre structuré du projet " + projetId + " n'est pas renseigné"));
        return new ProjetAutorise(projet, perimetre);
    }

    /**
     * Existence et propriétaire seulement (sans exiger de périmètre), par ex. pour l'historique des extractions.
     *
     * @throws ResourceNotFoundException si le projet n'existe pas (404)
     * @throws AccessDeniedException     si un chercheur demande le projet d'un autre (403)
     */
    public Projet verifierProjet(Long projetId, String utilisateurId, boolean membreComite) {
        Projet projet = projetRepository.findById(projetId)
                .orElseThrow(() -> new ResourceNotFoundException("Projet " + projetId + " introuvable"));
        if (!membreComite && !projet.getChercheurId().equals(utilisateurId)) {
            throw new AccessDeniedException("Projet d'un autre chercheur");
        }
        return projet;
    }
}
