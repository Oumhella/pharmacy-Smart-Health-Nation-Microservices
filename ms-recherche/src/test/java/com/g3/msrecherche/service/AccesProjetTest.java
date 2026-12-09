package com.g3.msrecherche.service;

import com.g3.msrecherche.dto.perimetre.Domaine;
import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.dto.perimetre.Periode;
import com.g3.msrecherche.dto.perimetre.Region;
import com.g3.msrecherche.entity.Projet;
import com.g3.msrecherche.entity.StatutProjet;
import com.g3.msrecherche.exception.BusinessException;
import com.g3.msrecherche.exception.ResourceNotFoundException;
import com.g3.msrecherche.repository.PerimetreRepository;
import com.g3.msrecherche.repository.ProjetRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccesProjetTest {

    static final PerimetreRecherche PERIMETRE = new PerimetreRecherche(Set.of(Region.FES_MEKNES),
            new Periode(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31)),
            null, null, null, null, null, Set.of(Domaine.PERSON));

    @Mock
    private ProjetRepository projetRepository;

    @Mock
    private PerimetreRepository perimetreRepository;

    @InjectMocks
    private AccesProjet accesProjet;

    static Projet projet(Long id, String chercheurId, StatutProjet statut) {
        Projet projet = new Projet();
        org.springframework.test.util.ReflectionTestUtils.setField(projet, "id", id);
        projet.setTitre("Projet " + id);
        projet.setDescription("Description");
        projet.setChercheurId(chercheurId);
        projet.setStatut(statut);
        return projet;
    }

    @Test
    void leChercheurProprietaireAccedeASonProjet() {
        when(projetRepository.findById(1L)).thenReturn(Optional.of(projet(1L, "chercheur-1", StatutProjet.SOUMIS)));
        when(perimetreRepository.trouverParProjet(1L)).thenReturn(Optional.of(PERIMETRE));

        assertThat(accesProjet.verifier(1L, "chercheur-1", false).perimetre()).isEqualTo(PERIMETRE);
    }

    @Test
    void unAutreChercheurEstRefuse() {
        when(projetRepository.findById(1L)).thenReturn(Optional.of(projet(1L, "chercheur-1", StatutProjet.SOUMIS)));

        assertThatThrownBy(() -> accesProjet.verifier(1L, "chercheur-2", false))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(perimetreRepository);
    }

    @Test
    void leComiteAccedeATousLesProjets() {
        when(projetRepository.findById(1L)).thenReturn(Optional.of(projet(1L, "chercheur-1", StatutProjet.SOUMIS)));
        when(perimetreRepository.trouverParProjet(1L)).thenReturn(Optional.of(PERIMETRE));

        assertThat(accesProjet.verifier(1L, "membre-comite", true).projet().getId()).isEqualTo(1L);
    }

    @Test
    void unProjetInexistantDonne404() {
        when(projetRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accesProjet.verifier(9L, "chercheur-1", false))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void unPerimetreNonRenseigneDonne409() {
        when(projetRepository.findById(1L)).thenReturn(Optional.of(projet(1L, "chercheur-1", StatutProjet.SOUMIS)));
        when(perimetreRepository.trouverParProjet(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accesProjet.verifier(1L, "chercheur-1", false))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("périmètre structuré");
    }
}
