package com.g1.msidentiteins.web.compte;

import com.g1.msidentiteins.entity.Role;
import com.g1.msidentiteins.security.MethodSecurityConfig;
import com.g1.msidentiteins.service.compte.AffectationEtablissementService;
import com.g1.msidentiteins.service.compte.CrudService;
import com.g1.msidentiteins.web.dto.compte.AffectationRequest;
import com.g1.msidentiteins.web.dto.compte.AffectationResponse;
import com.g1.msidentiteins.web.dto.compte.AffectationUpdateRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.List;
import java.util.function.Function;

/**
 * CRUD plus établissement affectations, for MEDECIN, DECLARANT_HOPITAL and RECEPTIONNISTE.
 * <ul>
 *     <li>{@code GET /{id}/affectations}: all affectations</li>
 *     <li>{@code POST /{id}/affectations}: add one (201)</li>
 *     <li>{@code PATCH /{id}/affectations/{affectationId}}: partial update (service, status)</li>
 *     <li>{@code DELETE /{id}/affectations/{affectationId}}: deactivate (returns the affectation)</li>
 *     <li>{@code GET /{id}/etablissements-autorises}: ACTIVE affectations of an ACTIVE account</li>
 * </ul>
 * An id belonging to another role answers 404.
 * <p>
 * Secured here (not only on the concrete controllers): for inherited methods Spring Security
 * looks up a class-level {@code @PreAuthorize} on the method's declaring class.
 */
@PreAuthorize(MethodSecurityConfig.CAN_MANAGE_ACCOUNTS)
public abstract class AbstractCompteAvecAffectationsController<C, U, R> extends AbstractCompteController<C, U, R> {

    private final AffectationEtablissementService affectations;
    private final Role role;

    protected AbstractCompteAvecAffectationsController(CrudService<Long, C, U, R> service, Function<R, Long> idOf,
                                                       AffectationEtablissementService affectations, Role role) {
        super(service, idOf);
        this.affectations = affectations;
        this.role = role;
    }

    @PreAuthorize(MethodSecurityConfig.CAN_READ_ACCOUNTS) // method level wins over the class-level rule
    @GetMapping("/{id}/affectations")
    public List<AffectationResponse> listAffectations(@PathVariable Long id) {
        return affectations.list(role, id);
    }

    @PostMapping("/{id}/affectations")
    @ResponseStatus(HttpStatus.CREATED)
    public AffectationResponse addAffectation(@PathVariable Long id, @Valid @RequestBody AffectationRequest request) {
        return affectations.add(role, id, request);
    }

    @PatchMapping("/{id}/affectations/{affectationId}")
    public AffectationResponse updateAffectation(@PathVariable Long id, @PathVariable Long affectationId,
                                                 @Valid @RequestBody AffectationUpdateRequest request) {
        return affectations.update(role, id, affectationId, request);
    }

    @DeleteMapping("/{id}/affectations/{affectationId}")
    public AffectationResponse deactivateAffectation(@PathVariable Long id, @PathVariable Long affectationId) {
        return affectations.deactivate(role, id, affectationId);
    }

    @PreAuthorize(MethodSecurityConfig.CAN_READ_ACCOUNTS) // method level wins over the class-level rule
    @GetMapping("/{id}/etablissements-autorises")
    public List<AffectationResponse> etablissementsAutorises(@PathVariable Long id) {
        return affectations.listEtablissementsAutorises(role, id);
    }
}
