package com.g4.macertsoc.admin;

import com.g4.macertsoc.admin.ServiceAdministration.ModificationSource;
import com.g4.macertsoc.admin.ServiceAdministration.NouveauReferent;
import com.g4.macertsoc.admin.ServiceAdministration.ReferentVue;
import com.g4.macertsoc.admin.ServiceAdministration.SourceVue;
import com.g4.macertsoc.securite.UtilisateurCourant;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Administration de S3 (T28) : {@code SUPER_ADMIN} uniquement. */
@RestController
@RequestMapping("/api/v1/macert/admin")
public class AdministrationControleur {

    private final ServiceAdministration service;

    public AdministrationControleur(ServiceAdministration service) {
        this.service = service;
    }

    @GetMapping("/referents")
    public List<ReferentVue> referents() {
        return service.listerReferents();
    }

    @PostMapping("/referents")
    @ResponseStatus(HttpStatus.CREATED)
    public ReferentVue ajouterReferent(@Valid @RequestBody NouveauReferent d, UtilisateurCourant admin) {
        return service.ajouterReferent(d, admin);
    }

    @DeleteMapping("/referents/{uid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retirerReferent(@PathVariable String uid, @RequestParam(required = false) String service,
                                UtilisateurCourant admin) {
        this.service.retirerReferent(uid, service, admin);
    }

    @GetMapping("/sources")
    public List<SourceVue> sources() {
        return service.listerSources();
    }

    @PutMapping("/sources/{service}")
    public SourceVue modifierSource(@PathVariable("service") String nomService, @Valid @RequestBody ModificationSource d,
                                    UtilisateurCourant admin) {
        return service.modifierSource(nomService, d, admin);
    }
}
