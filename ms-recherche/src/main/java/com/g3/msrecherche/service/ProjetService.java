package com.g3.msrecherche.service;

import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.dto.projet.CreerProjetRequest;
import com.g3.msrecherche.dto.projet.PageResponse;
import com.g3.msrecherche.dto.projet.ProjetDetailResponse;
import com.g3.msrecherche.dto.projet.ProjetResumeResponse;
import com.g3.msrecherche.dto.projet.StatistiquesProjetResponse;
import com.g3.msrecherche.entity.DecisionComite;
import com.g3.msrecherche.entity.Projet;
import com.g3.msrecherche.entity.StatutProjet;
import com.g3.msrecherche.exception.BusinessException;
import com.g3.msrecherche.exception.ResourceNotFoundException;
import com.g3.msrecherche.mapper.ProjetMapper;
import com.g3.msrecherche.repository.DecisionComiteRepository;
import com.g3.msrecherche.repository.PerimetreRepository;
import com.g3.msrecherche.repository.ProjetRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Dépôt, consultation et suivi des projets de recherche (espace Chercheur).
 * Responsable : Personne 1.
 * <p>
 * Le chercheur est toujours l'utilisateur du JWT (« sub ») et le statut initial est imposé par le
 * serveur (SOUMIS) : ces valeurs ne viennent jamais de la requête. Un chercheur ne voit que ses projets.
 */
@Service
@Transactional(readOnly = true)
public class ProjetService {

    private static final int TAILLE_MAX = 100;
    private static final int NB_RECENTS = 3;

    private final ProjetRepository projetRepository;
    private final PerimetreRepository perimetreRepository;
    private final DecisionComiteRepository decisionComiteRepository;

    public ProjetService(ProjetRepository projetRepository,
                         PerimetreRepository perimetreRepository,
                         DecisionComiteRepository decisionComiteRepository) {
        this.projetRepository = projetRepository;
        this.perimetreRepository = perimetreRepository;
        this.decisionComiteRepository = decisionComiteRepository;
    }

    /**
     * Dépose un projet au nom du chercheur authentifié, au statut initial SOUMIS.
     * Le périmètre structuré est enregistré dans la colonne JSONB (non mappée dans l'entité).
     *
     * @param chercheurId « sub » du JWT
     */
    @Transactional
    public ProjetDetailResponse creerProjet(CreerProjetRequest request, String chercheurId) {
        Projet projet = new Projet();
        projet.setTitre(request.titre().strip());
        projet.setDescription(request.description().strip());
        projet.setObjectif(nettoyer(request.objectif()));
        projet.setPerimetre(nettoyer(request.perimetre()));
        projet.setChercheurId(chercheurId);
        projet.setStatut(StatutProjet.SOUMIS); // imposé par le serveur, jamais choisi par le client
        projet = projetRepository.saveAndFlush(projet);

        perimetreRepository.enregistrer(projet.getId(), request.perimetreStructure());
        return ProjetMapper.toDetail(projet, request.perimetreStructure(), List.of());
    }

    /**
     * Modifie un projet du chercheur tant qu'il est encore SOUMIS.
     *
     * @throws ResourceNotFoundException si le projet n'existe pas ou n'appartient pas au chercheur (404)
     * @throws BusinessException         si le projet n'est plus SOUMIS : périmètre figé (409)
     */
    @Transactional
    public ProjetDetailResponse modifierProjet(Long id, CreerProjetRequest request, String chercheurId) {
        Projet projet = projetDuChercheur(id, chercheurId);
        if (projet.getStatut() != StatutProjet.SOUMIS) {
            throw new BusinessException("Le périmètre du projet " + id + " n'est plus modifiable (statut "
                    + projet.getStatut() + ")");
        }

        projet.setTitre(request.titre().strip());
        projet.setDescription(request.description().strip());
        projet.setObjectif(nettoyer(request.objectif()));
        projet.setPerimetre(nettoyer(request.perimetre()));
        projet = projetRepository.saveAndFlush(projet);

        perimetreRepository.enregistrer(id, request.perimetreStructure());
        return ProjetMapper.toDetail(projet, request.perimetreStructure(),
                decisionComiteRepository.findByProjetIdOrderByDateDecisionDesc(id));
    }

    /**
     * Liste paginée des projets du chercheur, du plus récent au plus ancien.
     *
     * @param statut filtre facultatif sur le statut ({@code null} = tous)
     * @throws IllegalArgumentException si {@code page} ou {@code taille} est inférieur à 1 (400)
     */
    public PageResponse<ProjetResumeResponse> listerMesProjets(String chercheurId, StatutProjet statut,
                                                               int page, int taille) {
        Pageable pageable = PageRequest.of(page - 1, taille, Sort.by(Sort.Direction.DESC, "dateSoumission"));
        Page<Projet> resultat = (statut == null)
                ? projetRepository.findByChercheurId(chercheurId, pageable)
                : projetRepository.findByChercheurIdAndStatut(chercheurId, statut, pageable);
        return ProjetMapper.toPage(resultat);
    }

    /** Compteurs par statut et derniers dépôts du chercheur (accueil). */
    public StatistiquesProjetResponse statistiques(String chercheurId) {
        Map<StatutProjet, Long> parStatut = new LinkedHashMap<>();
        for (StatutProjet statut : StatutProjet.values()) {
            parStatut.put(statut, projetRepository.countByChercheurIdAndStatut(chercheurId, statut));
        }
        Pageable recents = PageRequest.of(0, NB_RECENTS, Sort.by(Sort.Direction.DESC, "dateSoumission"));
        List<ProjetResumeResponse> derniers = projetRepository.findByChercheurId(chercheurId, recents)
                .getContent().stream()
                .map(ProjetMapper::toResume)
                .toList();
        return new StatistiquesProjetResponse(parStatut, derniers);
    }

    /**
     * Détail d'un projet du chercheur, avec le périmètre structuré et l'historique des décisions.
     *
     * @throws ResourceNotFoundException si le projet n'existe pas ou n'appartient pas au chercheur (404)
     */
    public ProjetDetailResponse getProjet(Long id, String chercheurId) {
        Projet projet = projetDuChercheur(id, chercheurId);
        PerimetreRecherche perimetre = perimetreRepository.trouverParProjet(id).orElse(null);
        List<DecisionComite> decisions = decisionComiteRepository.findByProjetIdOrderByDateDecisionDesc(id);
        return ProjetMapper.toDetail(projet, perimetre, decisions);
    }

    /** Un projet d'un autre chercheur est traité comme introuvable (404), jamais révélé. */
    private Projet projetDuChercheur(Long id, String chercheurId) {
        return projetRepository.findById(id)
                .filter(projet -> projet.getChercheurId().equals(chercheurId))
                .orElseThrow(() -> new ResourceNotFoundException("Projet " + id + " introuvable"));
    }

    /** Espaces retirés ; une valeur vide devient null. */
    private static String nettoyer(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        return valeur.strip();
    }
}
