package com.g3.msrecherche.service;

import com.g3.msrecherche.dto.perimetre.Domaine;
import com.g3.msrecherche.dto.perimetre.PerimetreRecherche;
import com.g3.msrecherche.dto.perimetre.Periode;
import com.g3.msrecherche.dto.perimetre.Region;
import com.g3.msrecherche.dto.projet.CreerProjetRequest;
import com.g3.msrecherche.dto.projet.PageResponse;
import com.g3.msrecherche.dto.projet.ProjetDetailResponse;
import com.g3.msrecherche.dto.projet.ProjetResumeResponse;
import com.g3.msrecherche.dto.projet.StatistiquesProjetResponse;
import com.g3.msrecherche.entity.Projet;
import com.g3.msrecherche.entity.StatutProjet;
import com.g3.msrecherche.exception.BusinessException;
import com.g3.msrecherche.exception.ResourceNotFoundException;
import com.g3.msrecherche.repository.DecisionComiteRepository;
import com.g3.msrecherche.repository.PerimetreRepository;
import com.g3.msrecherche.repository.ProjetRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjetServiceTest {

    @Mock
    private ProjetRepository projetRepository;

    @Mock
    private PerimetreRepository perimetreRepository;

    @Mock
    private DecisionComiteRepository decisionComiteRepository;

    @InjectMocks
    private ProjetService service;

    // ---------- creerProjet ----------

    @Test
    void creerProjetImposeLeStatutSoumisEtLeChercheur() {
        when(projetRepository.saveAndFlush(any(Projet.class))).thenAnswer(invocation -> {
            Projet enregistre = invocation.getArgument(0);
            ReflectionTestUtils.setField(enregistre, "id", 1L);
            ReflectionTestUtils.setField(enregistre, "dateSoumission", Instant.parse("2026-12-01T10:00:00Z"));
            ReflectionTestUtils.setField(enregistre, "dateMiseAJour", Instant.parse("2026-12-01T10:00:00Z"));
            return enregistre;
        });

        ProjetDetailResponse response = service.creerProjet(request(), "chercheur-1");

        ArgumentCaptor<Projet> captor = ArgumentCaptor.forClass(Projet.class);
        verify(projetRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getStatut()).isEqualTo(StatutProjet.SOUMIS);
        assertThat(captor.getValue().getChercheurId()).isEqualTo("chercheur-1");
        assertThat(response.statut()).isEqualTo(StatutProjet.SOUMIS);

        verify(perimetreRepository).enregistrer(1L, request().perimetreStructure());
    }

    @Test
    void creerProjetNettoieLesChampsVides() {
        when(projetRepository.saveAndFlush(any(Projet.class))).thenAnswer(invocation -> {
            Projet enregistre = invocation.getArgument(0);
            ReflectionTestUtils.setField(enregistre, "id", 2L);
            ReflectionTestUtils.setField(enregistre, "dateSoumission", Instant.parse("2026-12-01T10:00:00Z"));
            ReflectionTestUtils.setField(enregistre, "dateMiseAJour", Instant.parse("2026-12-01T10:00:00Z"));
            return enregistre;
        });

        CreerProjetRequest brut = new CreerProjetRequest("  Titre  ", "  Description  ", "  ", "  ",
                request().perimetreStructure());

        service.creerProjet(brut, "chercheur-1");

        ArgumentCaptor<Projet> captor = ArgumentCaptor.forClass(Projet.class);
        verify(projetRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getTitre()).isEqualTo("Titre");
        assertThat(captor.getValue().getObjectif()).isNull();
        assertThat(captor.getValue().getPerimetre()).isNull();
    }

    // ---------- listerMesProjets ----------

    @Test
    void listerMesProjetsSansFiltreEstPagine() {
        Page<Projet> page = new PageImpl<>(List.of(projet(1L, "Projet A", StatutProjet.SOUMIS, "chercheur-1")),
                PageRequest.of(0, 5), 7);
        when(projetRepository.findByChercheurId(eq("chercheur-1"), any(Pageable.class))).thenReturn(page);

        PageResponse<ProjetResumeResponse> resultat = service.listerMesProjets("chercheur-1", null, 1, 5);

        assertThat(resultat.page()).isEqualTo(1);
        assertThat(resultat.taillePage()).isEqualTo(5);
        assertThat(resultat.total()).isEqualTo(7);
        assertThat(resultat.totalPages()).isEqualTo(2);
        assertThat(resultat.contenu()).extracting(ProjetResumeResponse::id).containsExactly(1L);
    }

    @Test
    void listerMesProjetsAvecFiltreUtiliseLeStatut() {
        when(projetRepository.findByChercheurIdAndStatut(eq("chercheur-1"), eq(StatutProjet.ACCEPTE),
                any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(projet(3L, "Projet accepté", StatutProjet.ACCEPTE, "chercheur-1"))));

        PageResponse<ProjetResumeResponse> resultat =
                service.listerMesProjets("chercheur-1", StatutProjet.ACCEPTE, 1, 10);

        assertThat(resultat.contenu()).extracting(ProjetResumeResponse::statut)
                .containsExactly(StatutProjet.ACCEPTE);
        verify(projetRepository, never()).findByChercheurId(any(), any());
    }

    // ---------- getProjet ----------

    @Test
    void getProjetDUnAutreChercheurDonne404() {
        when(projetRepository.findById(5L))
                .thenReturn(Optional.of(projet(5L, "Projet B", StatutProjet.SOUMIS, "chercheur-2")));

        assertThatThrownBy(() -> service.getProjet(5L, "chercheur-1"))
                .isInstanceOf(ResourceNotFoundException.class);

        verifyNoInteractions(perimetreRepository, decisionComiteRepository);
    }

    @Test
    void getProjetInexistantDonne404() {
        when(projetRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getProjet(9L, "chercheur-1"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------- modifierProjet ----------

    @Test
    void modifierProjetHorsStatutSoumisDonne409() {
        when(projetRepository.findById(5L))
                .thenReturn(Optional.of(projet(5L, "Projet C", StatutProjet.ACCEPTE, "chercheur-1")));

        assertThatThrownBy(() -> service.modifierProjet(5L, request(), "chercheur-1"))
                .isInstanceOf(BusinessException.class);

        verify(projetRepository, never()).saveAndFlush(any());
        verifyNoInteractions(perimetreRepository);
    }

    @Test
    void modifierProjetSoumisEnregistreLePerimetre() {
        when(projetRepository.findById(5L))
                .thenReturn(Optional.of(projet(5L, "Projet D", StatutProjet.SOUMIS, "chercheur-1")));
        when(projetRepository.saveAndFlush(any(Projet.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(decisionComiteRepository.findByProjetIdOrderByDateDecisionDesc(5L)).thenReturn(List.of());

        ProjetDetailResponse response = service.modifierProjet(5L, request(), "chercheur-1");

        assertThat(response.statut()).isEqualTo(StatutProjet.SOUMIS);
        verify(perimetreRepository).enregistrer(eq(5L), eq(request().perimetreStructure()));
    }

    // ---------- statistiques ----------

    @Test
    void statistiquesCompteLesProjetsParStatut() {
        when(projetRepository.countByChercheurIdAndStatut("chercheur-1", StatutProjet.SOUMIS)).thenReturn(2L);
        when(projetRepository.countByChercheurIdAndStatut("chercheur-1", StatutProjet.EN_EVALUATION)).thenReturn(0L);
        when(projetRepository.countByChercheurIdAndStatut("chercheur-1", StatutProjet.ACCEPTE)).thenReturn(1L);
        when(projetRepository.countByChercheurIdAndStatut("chercheur-1", StatutProjet.REFUSE)).thenReturn(0L);
        when(projetRepository.findByChercheurId(eq("chercheur-1"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(projet(1L, "Projet A", StatutProjet.SOUMIS, "chercheur-1"))));

        StatistiquesProjetResponse resultat = service.statistiques("chercheur-1");

        assertThat(resultat.parStatut())
                .containsEntry(StatutProjet.SOUMIS, 2L)
                .containsEntry(StatutProjet.ACCEPTE, 1L);
        assertThat(resultat.recents()).extracting(ProjetResumeResponse::id).containsExactly(1L);
    }

    // ---------- utilitaires ----------

    private static CreerProjetRequest request() {
        return new CreerProjetRequest("Diabète", "Description", "Objectif", "Justification",
                new PerimetreRecherche(Set.of(Region.RABAT_SALE_KENITRA),
                        new Periode(LocalDate.of(2020, 1, 1), LocalDate.of(2025, 12, 31)),
                        Set.of(), Set.of("40-44"),
                        Set.of("http://snomed.info/sct|44054006"), Set.of(), Set.of(),
                        Set.of(Domaine.PERSON)));
    }

    private static Projet projet(Long id, String titre, StatutProjet statut, String chercheurId) {
        Projet projet = new Projet();
        projet.setTitre(titre);
        projet.setDescription("Description");
        projet.setPerimetre("Justification");
        projet.setChercheurId(chercheurId);
        projet.setStatut(statut);
        ReflectionTestUtils.setField(projet, "id", id);
        ReflectionTestUtils.setField(projet, "dateSoumission", Instant.parse("2026-12-01T10:00:00Z"));
        ReflectionTestUtils.setField(projet, "dateMiseAJour", Instant.parse("2026-12-01T10:00:00Z"));
        return projet;
    }
}
