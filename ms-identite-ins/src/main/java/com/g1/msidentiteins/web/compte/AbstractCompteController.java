package com.g1.msidentiteins.web.compte;

import com.g1.msidentiteins.security.MethodSecurityConfig;
import com.g1.msidentiteins.service.compte.CrudService;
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
import java.util.function.Function;

/**
 * CRUD endpoints shared by the role controllers (concrete controllers set the path, the role
 * service and {@code @PreAuthorize}). Returns DTOs only; the role always comes from the endpoint.
 * <ul>
 *     <li>{@code POST /}: create (201 + Location)</li>
 *     <li>{@code GET /{id}}: read</li>
 *     <li>{@code GET /?page=&size=&sort=}: paginated list</li>
 *     <li>{@code PATCH /{id}}: partial update (absent/null fields unchanged)</li>
 *     <li>{@code DELETE /{id}}: deactivate (soft delete, 204)</li>
 * </ul>
 * <p>
 * Secured here (not only on the concrete controllers): for inherited methods Spring Security
 * looks up a class-level {@code @PreAuthorize} on the method's declaring class.
 */
@PreAuthorize(MethodSecurityConfig.CAN_MANAGE_ACCOUNTS)
public abstract class AbstractCompteController<C, U, R> {

    private final CrudService<Long, C, U, R> service;
    private final Function<R, Long> idOf;

    protected AbstractCompteController(CrudService<Long, C, U, R> service, Function<R, Long> idOf) {
        this.service = service;
        this.idOf = idOf;
    }

    @PostMapping
    public ResponseEntity<R> create(@Valid @RequestBody C request) {
        R created = service.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}")
                .buildAndExpand(idOf.apply(created)).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @PreAuthorize(MethodSecurityConfig.CAN_READ_ACCOUNTS) // method level wins over the class-level rule
    @GetMapping("/{id}")
    public R getById(@PathVariable Long id) {
        return service.getById(id);
    }

    @PreAuthorize(MethodSecurityConfig.CAN_READ_ACCOUNTS) // method level wins over the class-level rule
    @GetMapping
    public PageResponse<R> getAll(@PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.of(service.getAll(pageable));
    }

    @PatchMapping("/{id}")
    public R update(@PathVariable Long id, @Valid @RequestBody U request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}
