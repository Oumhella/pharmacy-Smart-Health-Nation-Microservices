package com.g4.macertsoc.recommandations;

import com.g4.macertsoc.incident.GroupePlateforme;
import com.g4.macertsoc.incident.StatutRecommandation;
import com.g4.macertsoc.pagination.PageReponse;
import com.g4.macertsoc.recommandations.ServiceRecommandations.Confirmation;
import com.g4.macertsoc.recommandations.ServiceRecommandations.FiltreRecommandations;
import com.g4.macertsoc.recommandations.ServiceRecommandations.Modification;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.vue.Vues.RecommandationVue;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Recommandations (§12) : lecture cloisonnée, confirmation par le destinataire, modification par l'analyste. */
@RestController
@RequestMapping("/api/v1/macert/recommandations")
public class RecommandationsControleur {

    private final ServiceRecommandations service;

    public RecommandationsControleur(ServiceRecommandations service) {
        this.service = service;
    }

    @GetMapping
    public PageReponse<RecommandationVue> lister(
            UtilisateurCourant u,
            @RequestParam(required = false) GroupePlateforme groupe,
            @RequestParam(required = false) String service,
            @RequestParam(required = false) StatutRecommandation statut,
            @RequestParam(name = "en_retard", required = false) Boolean enRetard,
            @RequestParam(required = false) String incident,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return this.service.lister(u, new FiltreRecommandations(groupe, service, statut, enRetard, incident), page, size);
    }

    @GetMapping("/{id}")
    public RecommandationVue detail(@PathVariable String id, UtilisateurCourant u) {
        return service.detail(id, u);
    }

    @PatchMapping("/{id}")
    public RecommandationVue modifier(@PathVariable String id, @Valid @RequestBody Modification m, UtilisateurCourant u) {
        return service.modifier(id, m, u);
    }

    @PostMapping("/{id}/confirmation")
    public RecommandationVue confirmer(@PathVariable String id, @Valid @RequestBody Confirmation c, UtilisateurCourant u) {
        return service.confirmer(id, c, u);
    }
}
