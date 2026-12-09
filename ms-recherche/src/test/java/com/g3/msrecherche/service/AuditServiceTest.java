package com.g3.msrecherche.service;

import com.g3.msrecherche.dto.AuditEntryResponse;
import com.g3.msrecherche.entity.JournalAudit;
import com.g3.msrecherche.repository.JournalAuditRepository;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.TestingAuthenticationToken;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuditServiceTest {

    private final JournalAuditRepository repository = mock(JournalAuditRepository.class);
    private final AuditService service = new AuditService(repository);

    @Test
    void recordsTheAuthenticatedActorAndRole() {
        var authentication = new TestingAuthenticationToken(
                "researcher-1",
                null,
                "ROLE_CHERCHEUR");

        service.tracer(authentication, "CONSULTATION", "projet:7", "agrégats uniquement");

        var captor = org.mockito.ArgumentCaptor.forClass(JournalAudit.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getActeurId()).isEqualTo("researcher-1");
        assertThat(captor.getValue().getRole()).isEqualTo("CHERCHEUR");
        assertThat(captor.getValue().getAction()).isEqualTo("CONSULTATION");
        assertThat(captor.getValue().getRessource()).isEqualTo("projet:7");
    }

    @Test
    void mapsJournalEntriesToThePaginatedResponse() {
        JournalAudit entry = new JournalAudit();
        entry.setActeurId("admin-1");
        entry.setRole("SUPER_ADMIN");
        entry.setAction("CONSULTATION_AUDIT");
        entry.setRessource("/api/v1/recherche/audit");
        when(repository.findAll(any(PageRequest.class)))
                .thenReturn(new PageImpl<>(List.of(entry)));

        Page<AuditEntryResponse> result = service.consulterJournal(PageRequest.of(0, 50));

        assertThat(result.getContent()).singleElement().satisfies(response -> {
            assertThat(response.actorId()).isEqualTo("admin-1");
            assertThat(response.action()).isEqualTo("CONSULTATION_AUDIT");
        });
        verify(repository).findAll(any(PageRequest.class));
    }
}
