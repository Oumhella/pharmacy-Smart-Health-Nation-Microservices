package com.g4.mscertificationdmia.api;

import com.g4.mscertificationdmia.api.dto.DecisionRequest;
import com.g4.mscertificationdmia.api.dto.DecisionResponse;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.service.DecisionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Committee decisions (spec 7.2 "Committee"). */
@RestController
@RequestMapping("/api/v1/certification")
public class DecisionController {

    private final DecisionService service;

    public DecisionController(DecisionService service) {
        this.service = service;
    }

    @PostMapping("/dossiers/{id}/decision")
    @PreAuthorize("hasRole('MEMBRE_COMITE')")
    public ResponseEntity<DecisionResponse> decide(@PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        var result = service.decide(id, request.outcome(), request.justification(), CurrentUser.current());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(DecisionResponse.of(result.decision(), result.registryEntry(), true));
    }

    /** Decision history, also visible to the dossier's owner. */
    @GetMapping("/dossiers/{id}/decisions")
    @PreAuthorize("hasAnyRole('CHERCHEUR','AGENT_AGENCE','MEMBRE_COMITE')")
    public List<DecisionResponse> history(@PathVariable UUID id) {
        CurrentUser user = CurrentUser.current();
        return service.history(id, user).stream().map(d -> DecisionResponse.of(d, user.isStaff())).toList();
    }
}
