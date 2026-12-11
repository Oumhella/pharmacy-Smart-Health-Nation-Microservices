package ma.healthnation.pharmacy.controller;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import ma.healthnation.pharmacy.service.PrivatePharmacyApplicationService;
import ma.healthnation.pharmacy.service.RegistryHistory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admin queue for private-pharmacy applications submitted by the Citizen Layer. */
@Validated
@RestController
@RequestMapping("/api/v1/sentinel/admin/pharmacy-integration-requests")
public class PrivatePharmacyApplicationAdminController {
    private final PrivatePharmacyApplicationService applications;
    private final RegistryHistory history;

    public PrivatePharmacyApplicationAdminController(PrivatePharmacyApplicationService applications,
                                                     RegistryHistory history) {
        this.applications = applications;
        this.history = history;
    }

    @GetMapping
    public PrivatePharmacyApplicationService.PageResult list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") @jakarta.validation.constraints.Min(0) int page,
            @RequestParam(defaultValue = "25") @jakarta.validation.constraints.Min(1)
            @jakarta.validation.constraints.Max(100) int size) {
        PharmacyController.requireAdmin(jwt);
        return applications.list(status, page, size);
    }

    @GetMapping("/{requestId}")
    public PrivatePharmacyApplicationService.ApplicationDetail get(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID requestId) {
        PharmacyController.requireAdmin(jwt);
        return applications.get(requestId);
    }

    @PostMapping("/{requestId}/review")
    public PrivatePharmacyApplicationService.ApplicationDetail startReview(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID requestId) {
        PharmacyController.requireAdmin(jwt);
        return applications.startReview(requestId);
    }

    @PostMapping("/{requestId}/approve")
    public PrivatePharmacyApplicationService.ApplicationDetail approve(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID requestId,
            @Valid @RequestBody(required = false) DecisionRequest request) {
        PharmacyController.requireAdmin(jwt);
        return history.writeAs(jwt, () -> applications.approve(requestId, actorUid(jwt),
                request == null ? null : request.note()));
    }

    @PostMapping("/{requestId}/reject")
    public PrivatePharmacyApplicationService.ApplicationDetail reject(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID requestId,
            @Valid @RequestBody DecisionRequest request) {
        PharmacyController.requireAdmin(jwt);
        return history.writeAs(jwt, () -> applications.reject(requestId, actorUid(jwt), request.note()));
    }

    private String actorUid(Jwt jwt) {
        String uid = jwt.getClaimAsString("uid");
        return uid == null || uid.isBlank() ? jwt.getSubject() : uid;
    }

    public record DecisionRequest(@Size(max = 1000) String note) {}
}
