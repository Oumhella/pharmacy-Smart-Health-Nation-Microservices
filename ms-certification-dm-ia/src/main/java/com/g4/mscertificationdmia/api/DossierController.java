package com.g4.mscertificationdmia.api;

import com.g4.mscertificationdmia.api.dto.ComplementRequestResponse;
import com.g4.mscertificationdmia.api.dto.DossierDetailResponse;
import com.g4.mscertificationdmia.api.dto.DossierResponse;
import com.g4.mscertificationdmia.api.dto.DossierSummaryResponse;
import com.g4.mscertificationdmia.api.dto.OpenDossierRequest;
import com.g4.mscertificationdmia.api.dto.PageResponse;
import com.g4.mscertificationdmia.api.dto.RequestComplementRequest;
import com.g4.mscertificationdmia.api.dto.SubmitDossierRequest;
import com.g4.mscertificationdmia.domain.DossierStatus;
import com.g4.mscertificationdmia.domain.RiskClass;
import com.g4.mscertificationdmia.security.BearerTokens;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.service.DossierService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/certification")
public class DossierController {

    private final DossierService service;

    public DossierController(DossierService service) {
        this.service = service;
    }

    @PostMapping("/dossiers")
    @PreAuthorize("hasRole('CHERCHEUR')")
    public ResponseEntity<DossierResponse> open(@Valid @RequestBody OpenDossierRequest request) {
        var dossier = service.open(request.aiId(), CurrentUser.current(), BearerTokens.current());
        return ResponseEntity.status(HttpStatus.CREATED).body(DossierResponse.from(dossier));
    }

    /** Own dossiers only. The literal path wins over /dossiers/{id}. */
    @GetMapping("/dossiers/mine")
    @PreAuthorize("hasRole('CHERCHEUR')")
    public PageResponse<DossierSummaryResponse> mine(@RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(service.mine(CurrentUser.current(), page, size),
                DossierSummaryResponse::forResearcher);
    }

    /** Staff queue (evaluator screen) and committee "decisions queue" (?status=EVALUATED). */
    @GetMapping("/dossiers")
    @PreAuthorize("hasAnyRole('AGENT_AGENCE','MEMBRE_COMITE')")
    public PageResponse<DossierSummaryResponse> list(@RequestParam(required = false) DossierStatus status,
                                                     @RequestParam(required = false) RiskClass riskClass,
                                                     @RequestParam(required = false) String assignedTo,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "20") int size) {
        return PageResponse.of(service.list(status, riskClass, assignedTo, page, size),
                DossierSummaryResponse::forStaff);
    }

    @GetMapping("/dossiers/{id}")
    @PreAuthorize("hasAnyRole('CHERCHEUR','AGENT_AGENCE','MEMBRE_COMITE')")
    public DossierDetailResponse get(@PathVariable UUID id) {
        CurrentUser user = CurrentUser.current();
        return DossierDetailResponse.of(service.detail(id, user), user.isStaff());
    }

    @PostMapping("/dossiers/{id}/submit")
    @PreAuthorize("hasRole('CHERCHEUR')")
    public DossierResponse submit(@PathVariable UUID id,
                                  @Valid @RequestBody(required = false) SubmitDossierRequest request) {
        String message = request == null ? null : request.message();
        return DossierResponse.from(service.submit(id, message, CurrentUser.current()));
    }

    @PostMapping("/dossiers/{id}/withdraw")
    @PreAuthorize("hasRole('CHERCHEUR')")
    public DossierResponse withdraw(@PathVariable UUID id) {
        return DossierResponse.from(service.withdraw(id, CurrentUser.current()));
    }

    @PostMapping("/dossiers/{id}/claim")
    @PreAuthorize("hasRole('AGENT_AGENCE')")
    public DossierResponse claim(@PathVariable UUID id) {
        return DossierResponse.from(service.claim(id, CurrentUser.current(), BearerTokens.current()));
    }

    @PostMapping("/dossiers/{id}/complements")
    @PreAuthorize("hasRole('AGENT_AGENCE')")
    public ResponseEntity<ComplementRequestResponse> requestComplement(
            @PathVariable UUID id,
            @Valid @RequestBody RequestComplementRequest request) {
        var complement = service.requestComplement(id, request.message(), CurrentUser.current());
        return ResponseEntity.status(HttpStatus.CREATED).body(ComplementRequestResponse.from(complement));
    }

    @PostMapping("/dossiers/{id}/accept")
    @PreAuthorize("hasRole('AGENT_AGENCE')")
    public DossierResponse accept(@PathVariable UUID id) {
        return DossierResponse.from(service.accept(id, CurrentUser.current()));
    }
}
