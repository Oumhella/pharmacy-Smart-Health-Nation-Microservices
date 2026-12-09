package com.g3.msrecherche.service;

import com.g3.msrecherche.repository.JournalAuditRepository;
import com.g3.msrecherche.dto.AuditEntryResponse;
import com.g3.msrecherche.entity.JournalAudit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

/**
 * Journal d'audit des opérations sensibles.
 * Responsable : Personne 3 (utilisé par tous).
 */
@Service
@Transactional
public class AuditService {

    private final JournalAuditRepository journalAuditRepository;

    public AuditService(JournalAuditRepository journalAuditRepository) {
        this.journalAuditRepository = journalAuditRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void tracer(Authentication authentication, String action, String resource, String details) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new IllegalStateException("Impossible d'auditer une action sans identité authentifiée.");
        }

        String role = authentication.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .filter(authority -> authority.startsWith("ROLE_"))
                .map(authority -> authority.substring("ROLE_".length()))
                .findFirst()
                .orElse(null);

        tracer(authentication.getName(), role, action, resource, details);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void tracer(String acteurId, String role, String action, String resource, String details) {
        if (acteurId == null || acteurId.isBlank()) {
            throw new IllegalStateException("Impossible d'auditer une action sans identité authentifiée.");
        }

        JournalAudit entry = new JournalAudit();
        entry.setActeurId(acteurId);
        entry.setRole(role);
        entry.setAction(Objects.requireNonNull(action, "action"));
        entry.setRessource(resource);
        entry.setDetails(details);
        journalAuditRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public Page<AuditEntryResponse> consulterJournal(Pageable pageable) {
        return journalAuditRepository.findAll(pageable).map(AuditService::toResponse);
    }

    private static AuditEntryResponse toResponse(JournalAudit entry) {
        return new AuditEntryResponse(
                entry.getId(),
                entry.getActeurId(),
                entry.getRole(),
                entry.getAction(),
                entry.getRessource(),
                entry.getDetails(),
                entry.getDateAction());
    }
}
