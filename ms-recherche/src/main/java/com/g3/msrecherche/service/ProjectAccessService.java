package com.g3.msrecherche.service;

import com.g3.msrecherche.entity.Projet;
import com.g3.msrecherche.entity.StatutProjet;
import com.g3.msrecherche.exception.BusinessException;
import com.g3.msrecherche.exception.ResourceNotFoundException;
import com.g3.msrecherche.repository.ProjetRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Contrôle d'accès aux projets avant toute lecture de données de cohorte ou extraction. */
@Service
@Transactional(readOnly = true)
public class ProjectAccessService {

    private final ProjetRepository projetRepository;

    public ProjectAccessService(ProjetRepository projetRepository) {
        this.projetRepository = projetRepository;
    }

    public Projet requireAcceptedProject(Long projectId, Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            throw new ResourceNotFoundException("Projet introuvable.");
        }
        Projet project = projetRepository.findById(projectId)
                .filter(candidate -> candidate.getChercheurId().equals(authentication.getName()))
                .orElseThrow(() -> new ResourceNotFoundException("Projet introuvable."));
        if (project.getStatut() != StatutProjet.ACCEPTE) {
            throw new BusinessException("Le projet doit être accepté pour accéder aux données.");
        }
        return project;
    }
}
