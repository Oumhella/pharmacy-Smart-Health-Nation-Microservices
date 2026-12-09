package com.g3.msrecherche.mapper;

import com.g3.msrecherche.dto.projet.PageResponse;
import com.g3.msrecherche.dto.projet.ProjetDetailResponse;
import com.g3.msrecherche.dto.projet.ProjetResumeResponse;
import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.entity.DecisionComite;
import com.g3.msrecherche.entity.Projet;
import org.springframework.data.domain.Page;

import java.util.List;

/** Conversion entités → DTO de l'espace Chercheur (Personne 1). */
public final class ProjetMapper {

    private ProjetMapper() {
    }

    public static ProjetResumeResponse toResume(Projet projet) {
        return new ProjetResumeResponse(
                projet.getId(),
                projet.getTitre(),
                projet.getStatut(),
                projet.getDateSoumission());
    }

    /** @param perimetreStructure périmètre structuré du projet, {@code null} s'il n'est pas renseigné */
    public static ProjetDetailResponse toDetail(Projet projet, PerimetreRecherche perimetreStructure,
                                                List<DecisionComite> decisions) {
        return new ProjetDetailResponse(
                projet.getId(),
                projet.getTitre(),
                projet.getDescription(),
                projet.getObjectif(),
                projet.getPerimetre(),
                perimetreStructure,
                projet.getStatut(),
                projet.getDateSoumission(),
                projet.getDateMiseAJour(),
                decisions.stream().map(ComiteMapper::toDecision).toList());
    }

    public static PageResponse<ProjetResumeResponse> toPage(Page<Projet> page) {
        return new PageResponse<>(
                page.getContent().stream().map(ProjetMapper::toResume).toList(),
                page.getNumber() + 1,
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }
}
