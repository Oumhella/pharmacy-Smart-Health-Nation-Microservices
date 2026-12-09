package com.g3.msrecherche.service;

import com.g3.msrecherche.entity.Projet;
import com.g3.msrecherche.entity.StatutProjet;
import com.g3.msrecherche.exception.BusinessException;
import com.g3.msrecherche.exception.ResourceNotFoundException;
import com.g3.msrecherche.repository.ProjetRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.TestingAuthenticationToken;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProjectAccessServiceTest {

    private final ProjetRepository repository = mock(ProjetRepository.class);
    private final ProjectAccessService service = new ProjectAccessService(repository);

    @Test
    void allowsOnlyTheOwnerOfAnAcceptedProject() {
        Projet project = project(StatutProjet.ACCEPTE);
        when(repository.findById(7L)).thenReturn(Optional.of(project));

        assertThat(service.requireAcceptedProject(
                7L,
                new TestingAuthenticationToken("researcher-1", null, "ROLE_CHERCHEUR")))
                .isSameAs(project);

        assertThatThrownBy(() -> service.requireAcceptedProject(
                7L,
                new TestingAuthenticationToken("researcher-2", null, "ROLE_CHERCHEUR")))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void rejectsProjectsThatHaveNotBeenAccepted() {
        when(repository.findById(7L)).thenReturn(Optional.of(project(StatutProjet.SOUMIS)));

        assertThatThrownBy(() -> service.requireAcceptedProject(
                7L,
                new TestingAuthenticationToken("researcher-1", null, "ROLE_CHERCHEUR")))
                .isInstanceOf(BusinessException.class);
    }

    private static Projet project(StatutProjet status) {
        Projet project = new Projet();
        project.setChercheurId("researcher-1");
        project.setStatut(status);
        return project;
    }
}
