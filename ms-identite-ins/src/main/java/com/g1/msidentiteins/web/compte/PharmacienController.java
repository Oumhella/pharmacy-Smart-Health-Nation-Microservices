package com.g1.msidentiteins.web.compte;

import com.g1.msidentiteins.security.MethodSecurityConfig;
import com.g1.msidentiteins.service.compte.PharmacienService;
import com.g1.msidentiteins.web.dto.compte.CompteCreateRequest;
import com.g1.msidentiteins.web.dto.compte.CompteUpdateRequest;
import com.g1.msidentiteins.web.dto.compte.CompteFormats;
import com.g1.msidentiteins.web.dto.compte.PharmacienResponse;
import com.g1.msidentiteins.web.dto.compte.VerificationCinResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code PHARMACIEN} accounts (professional profile owned by G3). Requests are the plain account
 * fields; responses are {@code {"compte": {...}, "inpe": "..."}} with the seeded INPE.
 */
@RestController
@RequestMapping(ComptesApi.PHARMACIENS)
@PreAuthorize(MethodSecurityConfig.CAN_MANAGE_ACCOUNTS)
public class PharmacienController extends AbstractCompteController<CompteCreateRequest, CompteUpdateRequest, PharmacienResponse> {

    private final PharmacienService pharmaciens;

    public PharmacienController(PharmacienService service) {
        super(service, response -> response.compte().id());
        this.pharmaciens = service;
    }

    /**
     * Does this CIN already have an account (any role)? {@code {"exists": false}}, or
     * {@code {"exists": true, "pharmacien": {"id", "statut", "inpe"}}} for a pharmacist, or
     * {@code {"exists": true}} for any other account (no details: patients, super admins and other
     * professionals are not exposed). Read scope {@code comptes.lecture} is enough.
     */
    @PreAuthorize(MethodSecurityConfig.CAN_READ_ACCOUNTS) // method level wins over the class-level rule
    @GetMapping("/verification-cin")
    public VerificationCinResponse verifierCin(
            @RequestParam @Pattern(regexp = CompteFormats.CIN_REGEX, message = CompteFormats.CIN_MESSAGE) String cin) {
        return pharmaciens.verifierCin(cin);
    }

    /** Also open to the pharmacist-creation scope (G2 Sentinel), which may only create brand-new accounts. */
    @Override
    @PreAuthorize(MethodSecurityConfig.CAN_CREATE_PHARMACISTS) // method level wins over the class-level rule
    public ResponseEntity<PharmacienResponse> create(@Valid @RequestBody CompteCreateRequest request) {
        return super.create(request);
    }
}
