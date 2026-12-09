package com.g4.mscertificationdmia.api;

import com.g4.mscertificationdmia.api.dto.CreateEvaluationRequest;
import com.g4.mscertificationdmia.api.dto.EvaluationResponse;
import com.g4.mscertificationdmia.api.dto.ManualResultsRequest;
import com.g4.mscertificationdmia.api.dto.PredictionEndpointRequest;
import com.g4.mscertificationdmia.domain.EvaluationMode;
import com.g4.mscertificationdmia.security.BearerTokens;
import com.g4.mscertificationdmia.security.CurrentUser;
import com.g4.mscertificationdmia.service.EvaluationService;
import com.g4.mscertificationdmia.service.EvaluationService.PredictionEndpointView;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Evaluation on sealed test sets (spec 4.2, 7.2 "Evaluator"). */
@RestController
@RequestMapping("/api/v1/certification")
public class EvaluationController {

    private final EvaluationService service;

    public EvaluationController(EvaluationService service) {
        this.service = service;
    }

    /** MANUAL -> 201 PLANNED ; AUTOMATED -> 202 RUNNING (background run). */
    @PostMapping("/dossiers/{id}/evaluations")
    @PreAuthorize("hasRole('AGENT_AGENCE')")
    public ResponseEntity<EvaluationResponse> create(@PathVariable UUID id,
                                                     @Valid @RequestBody CreateEvaluationRequest request) {
        var evaluation = service.create(id, request.mode(), request.testSetId(), CurrentUser.current(),
                BearerTokens.current());
        HttpStatus status = request.mode() == EvaluationMode.AUTOMATED ? HttpStatus.ACCEPTED : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(EvaluationResponse.from(service.get(evaluation.getId())));
    }

    @GetMapping("/dossiers/{id}/evaluations")
    @PreAuthorize("hasAnyRole('AGENT_AGENCE','MEMBRE_COMITE')")
    public List<EvaluationResponse> listForDossier(@PathVariable UUID id) {
        return service.listForDossier(id).stream().map(EvaluationResponse::from).toList();
    }

    @GetMapping("/evaluations/{id}")
    @PreAuthorize("hasAnyRole('AGENT_AGENCE','MEMBRE_COMITE')")
    public EvaluationResponse get(@PathVariable UUID id) {
        return EvaluationResponse.from(service.get(id));
    }

    /** Option A: manual entry of metrics, bias and robustness (MANUAL, not finalized). */
    @PutMapping("/evaluations/{id}/results")
    @PreAuthorize("hasRole('AGENT_AGENCE')")
    public EvaluationResponse enterResults(@PathVariable UUID id, @Valid @RequestBody ManualResultsRequest request) {
        return EvaluationResponse.from(service.enterResults(id, request.metrics().asMap(), request.bias().asMap(),
                request.robustness().asMap(), request.notes()));
    }

    /** Freezes the results, builds the report, dossier -> EVALUATED. */
    @PostMapping("/evaluations/{id}/finalize")
    @PreAuthorize("hasRole('AGENT_AGENCE')")
    public EvaluationResponse finalizeEvaluation(@PathVariable UUID id) {
        return EvaluationResponse.from(service.finalizeEvaluation(id, CurrentUser.current()));
    }

    /** Option B: relaunch after FAILED (202). */
    @PostMapping("/evaluations/{id}/retry")
    @PreAuthorize("hasRole('AGENT_AGENCE')")
    public ResponseEntity<EvaluationResponse> retry(@PathVariable UUID id) {
        service.retry(id, CurrentUser.current());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(EvaluationResponse.from(service.get(id)));
    }

    @GetMapping("/evaluations/{id}/report")
    @PreAuthorize("hasAnyRole('AGENT_AGENCE','MEMBRE_COMITE')")
    public Map<String, Object> report(@PathVariable UUID id) {
        return service.report(id);
    }

    /** Option B: the owner registers the prediction endpoint. The API key is never returned. */
    @PutMapping("/dossiers/{id}/prediction-endpoint")
    @PreAuthorize("hasRole('CHERCHEUR')")
    public PredictionEndpointView registerPredictionEndpoint(@PathVariable UUID id,
                                                             @Valid @RequestBody PredictionEndpointRequest request) {
        return service.registerPredictionEndpoint(id, request.url(), request.apiKey(), CurrentUser.current());
    }
}
