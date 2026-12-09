package com.g4.macertsoc.indicateurs;

import com.g4.macertsoc.indicateurs.ServiceIndicateurs.Calcul;
import com.g4.macertsoc.indicateurs.ServiceIndicateurs.Indicateurs;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.stats.ServiceStats;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Indicateurs et rapport réglementaire (F12, T27), statistiques de supervision (§9.9, T41). */
@RestController
@RequestMapping("/api/v1/macert")
public class IndicateursControleur {

    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final ServiceIndicateurs indicateurs;
    private final RapportPdf rapport;
    private final ServiceStats stats;

    public IndicateursControleur(ServiceIndicateurs indicateurs, RapportPdf rapport, ServiceStats stats) {
        this.indicateurs = indicateurs;
        this.rapport = rapport;
        this.stats = stats;
    }

    @GetMapping("/indicateurs")
    public Indicateurs indicateurs(
            UtilisateurCourant u,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant au) {
        return indicateurs.calculer(du, au, u);
    }

    @GetMapping("/indicateurs/rapport.pdf")
    public ResponseEntity<byte[]> rapport(
            UtilisateurCourant u,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant au) {
        Calcul calcul = indicateurs.calculerAvecDetail(du, au, u);
        String nom = "rapport-macert-" + JOUR.format(calcul.indicateurs().du()) + "-"
                + JOUR.format(calcul.indicateurs().au()) + ".pdf";
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nom).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(rapport.produire(calcul));
    }

    @GetMapping("/stats")
    public ServiceStats.Reponse stats() {
        return stats.lire();
    }
}
