package com.g3.msrecherche.mapper;

import com.g3.msrecherche.dto.comite.DecisionResponse;
import com.g3.msrecherche.dto.comite.DemandeDetailResponse;
import com.g3.msrecherche.dto.comite.DemandeResumeResponse;
import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.entity.DecisionComite;
import com.g3.msrecherche.entity.Projet;

import java.util.List;

/** Conversion entités → DTO de l'espace Comité (Personne 2). */
public final class ComiteMapper {

    private ComiteMapper() {
    }

    public static DemandeResumeResponse toResume(Projet projet) {
        return new DemandeResumeResponse(
                projet.getId(),
                projet.getTitre(),
                projet.getChercheurId(),
                projet.getStatut(),
                projet.getDateSoumission());
    }

    /** @param perimetreStructure périmètre structuré du projet, {@code null} s'il n'est pas renseigné */
    public static DemandeDetailResponse toDetail(Projet projet, PerimetreRecherche perimetreStructure,
                                                 List<DecisionComite> decisions) {
        return new DemandeDetailResponse(
                projet.getId(),
                projet.getTitre(),
                projet.getDescription(),
                projet.getObjectif(),
                projet.getPerimetre(),
                perimetreStructure,
                projet.getChercheurId(),
                projet.getStatut(),
                projet.getDateSoumission(),
                projet.getDateMiseAJour(),
                decisions.stream().map(ComiteMapper::toDecision).toList());
    }

    public static DecisionResponse toDecision(DecisionComite decision) {
        return new DecisionResponse(
                decision.getId(),
                decision.getProjet().getId(),
                decision.getTypeDecision(),
                decision.getCommentaire(),
                decision.getMembreComiteId(),
                decision.getDateDecision());
    }
}
