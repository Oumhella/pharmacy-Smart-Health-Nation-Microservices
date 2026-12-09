package com.g1.msidentiteins.web.compte;

import com.g1.msidentiteins.entity.Role;
import com.g1.msidentiteins.security.MethodSecurityConfig;
import com.g1.msidentiteins.service.compte.CompteSimpleService;
import com.g1.msidentiteins.web.dto.compte.CompteCreateRequest;
import com.g1.msidentiteins.web.dto.compte.CompteResponse;
import com.g1.msidentiteins.web.dto.compte.CompteUpdateRequest;
import com.g1.msidentiteins.web.dto.compte.PageResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

/**
 * CRUD of plain accounts (no role table) for one fixed role, delegating to
 * {@link CompteSimpleService}. The role comes from the subclass, never from the request.
 * <p>
 * Secured here (not only on the concrete controllers): for inherited methods Spring Security
 * looks up a class-level {@code @PreAuthorize} on the method's declaring class.
 */
@PreAuthorize(MethodSecurityConfig.CAN_MANAGE_ACCOUNTS)
public abstract class AbstractCompteSimpleController {

    private final CompteSimpleService service;
    private final Role role;

    protected AbstractCompteSimpleController(CompteSimpleService service, Role role) {
        this.service = service;
        this.role = role;
    }

    @PostMapping
    public ResponseEntity<CompteResponse> create(@Valid @RequestBody CompteCreateRequest request) {
        CompteResponse created = service.create(role, request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PreAuthorize(MethodSecurityConfig.CAN_READ_ACCOUNTS) // method level wins over the class-level rule
    @GetMapping("/{id}")
    public CompteResponse getById(@PathVariable Long id) {
        return service.getById(role, id);
    }

    @PreAuthorize(MethodSecurityConfig.CAN_READ_ACCOUNTS) // method level wins over the class-level rule
    @GetMapping
    public PageResponse<CompteResponse> getAll(@PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.of(service.getAll(role, pageable));
    }

    @PatchMapping("/{id}")
    public CompteResponse update(@PathVariable Long id, @Valid @RequestBody CompteUpdateRequest request) {
        return service.update(role, id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(role, id);
        return ResponseEntity.noContent().build();
    }
}
