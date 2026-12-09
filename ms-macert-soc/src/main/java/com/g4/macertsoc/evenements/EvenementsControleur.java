package com.g4.macertsoc.evenements;

import com.g4.macertsoc.evenements.ServiceEvenements.Alerte;
import com.g4.macertsoc.evenements.ServiceEvenements.AlerteRecue;
import com.g4.macertsoc.evenements.ServiceEvenements.FiltreEvenements;
import com.g4.macertsoc.pagination.PageReponse;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.vue.Vues.EvenementVue;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/** Porte commune des alertes (§11) : {@code POST /evenements} pour les services, lecture pour le SOC. */
@RestController
@RequestMapping("/api/v1/macert/evenements")
public class EvenementsControleur {

    private final ServiceEvenements service;

    public EvenementsControleur(ServiceEvenements service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public AlerteRecue recevoir(@Valid @RequestBody Alerte alerte, UtilisateurCourant emetteur) {
        return service.recevoir(alerte, emetteur);
    }

    @GetMapping
    public PageReponse<EvenementVue> lister(
            @RequestParam(required = false) String source,
            @RequestParam(required = false) Boolean rattache,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant au,
            @RequestParam(required = false) String incident,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return service.lister(new FiltreEvenements(source, rattache, du, au, incident), page, size);
    }

    @GetMapping("/{id}")
    public Object lire(@PathVariable String id, UtilisateurCourant u) {
        return service.lire(id, u);
    }
}
