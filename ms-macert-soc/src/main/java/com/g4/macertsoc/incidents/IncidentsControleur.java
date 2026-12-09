package com.g4.macertsoc.incidents;

import com.g4.macertsoc.evenements.ServiceEvenements;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.incidents.DemandesIncident.Assignation;
import com.g4.macertsoc.incidents.DemandesIncident.AssignationFaite;
import com.g4.macertsoc.incidents.DemandesIncident.Cloture;
import com.g4.macertsoc.incidents.DemandesIncident.Declaration;
import com.g4.macertsoc.incidents.DemandesIncident.DeclarationCreee;
import com.g4.macertsoc.incidents.DemandesIncident.FausseAlerte;
import com.g4.macertsoc.incidents.DemandesIncident.Qualification;
import com.g4.macertsoc.incidents.DemandesIncident.QualificationFaite;
import com.g4.macertsoc.incidents.DemandesIncident.StatutChange;
import com.g4.macertsoc.incidents.ServiceAuditsM4.DemandeAudit;
import com.g4.macertsoc.incidents.ServiceIncidents.FiltreIncidents;
import com.g4.macertsoc.incidents.ServiceMessages.NouveauMessage;
import com.g4.macertsoc.incidents.ServicePiecesJointes.Fichier;
import com.g4.macertsoc.m2.ServiceDecisionsS2;
import com.g4.macertsoc.m2.ServiceDecisionsS2.DecisionEnregistree;
import com.g4.macertsoc.m2.ServiceDecisionsS2.DemandeDecision;
import com.g4.macertsoc.m2.ServiceM2;
import com.g4.macertsoc.pagination.PageReponse;
import com.g4.macertsoc.recommandations.ServiceRecommandations;
import com.g4.macertsoc.recommandations.ServiceRecommandations.NouvelleRecommandation;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.vue.Vues.AuditVue;
import com.g4.macertsoc.vue.Vues.EvenementVue;
import com.g4.macertsoc.vue.Vues.IncidentDetail;
import com.g4.macertsoc.vue.Vues.IncidentResume;
import com.g4.macertsoc.vue.Vues.MessageVue;
import com.g4.macertsoc.vue.Vues.NotificationM2Vue;
import com.g4.macertsoc.vue.Vues.PieceJointeVue;
import com.g4.macertsoc.vue.Vues.RecommandationVue;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

/** Routes {@code /incidents} du §9.1 (rôles vérifiés par {@code SecuriteConfig}, périmètre par les services). */
@RestController
@RequestMapping("/api/v1/macert")
public class IncidentsControleur {

    private final ServiceIncidents incidents;
    private final ServiceMessages messages;
    private final ServicePiecesJointes piecesJointes;
    private final ServiceAuditsM4 audits;
    private final ServiceM2 m2;
    private final ServiceDecisionsS2 decisionsS2;
    private final ServiceRecommandations recommandations;
    private final ServiceEvenements evenements;

    public IncidentsControleur(ServiceIncidents incidents, ServiceMessages messages,
                               ServicePiecesJointes piecesJointes, ServiceAuditsM4 audits, ServiceM2 m2,
                               ServiceDecisionsS2 decisionsS2, ServiceRecommandations recommandations,
                               ServiceEvenements evenements) {
        this.incidents = incidents;
        this.messages = messages;
        this.piecesJointes = piecesJointes;
        this.audits = audits;
        this.m2 = m2;
        this.decisionsS2 = decisionsS2;
        this.recommandations = recommandations;
        this.evenements = evenements;
    }

    /* ------------------------------------------------------------------ cycle de vie */

    @PostMapping("/incidents")
    public ResponseEntity<DeclarationCreee> declarer(@Valid @RequestBody Declaration d, UtilisateurCourant u) {
        DeclarationCreee cree = incidents.declarer(d, u);
        return ResponseEntity.created(URI.create("/api/v1/macert/incidents/" + cree.numero())).body(cree);
    }

    @GetMapping("/incidents")
    public PageReponse<IncidentResume> lister(
            UtilisateurCourant u,
            @RequestParam(required = false) StatutIncident statut,
            @RequestParam(required = false) Gravite gravite,
            @RequestParam(required = false) TypeIncident type,
            @RequestParam(required = false) String etablissement,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant du,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant au,
            @RequestParam(required = false) String analyste,
            @RequestParam(name = "en_retard", required = false) Boolean enRetard,
            @RequestParam(required = false) Boolean m2,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort) {
        return incidents.lister(u, new FiltreIncidents(statut, gravite, type, etablissement, du, au, analyste, enRetard, m2),
                page, size, sort);
    }

    @GetMapping("/incidents/{numero}")
    public IncidentDetail detail(@PathVariable String numero, UtilisateurCourant u) {
        return incidents.detail(numero, u);
    }

    @PostMapping("/incidents/{numero}/assignation")
    public AssignationFaite assigner(@PathVariable String numero,
                                     @Valid @RequestBody(required = false) Assignation demande, UtilisateurCourant u) {
        return incidents.assigner(numero, demande, u);
    }

    @PostMapping("/incidents/{numero}/qualification")
    public QualificationFaite qualifier(@PathVariable String numero, @Valid @RequestBody Qualification q,
                                        UtilisateurCourant u) {
        return incidents.qualifier(numero, q, u);
    }

    @PostMapping("/incidents/{numero}/fausse-alerte")
    public StatutChange fausseAlerte(@PathVariable String numero, @Valid @RequestBody FausseAlerte d,
                                     UtilisateurCourant u) {
        return incidents.classerFausseAlerte(numero, d, u);
    }

    @PostMapping("/incidents/{numero}/cloture")
    public StatutChange cloturer(@PathVariable String numero, @Valid @RequestBody Cloture c, UtilisateurCourant u) {
        return incidents.cloturer(numero, c, u);
    }

    /* ------------------------------------------------------------------ échanges et pièces jointes */

    @PostMapping("/incidents/{numero}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public MessageVue envoyerMessage(@PathVariable String numero, @Valid @RequestBody NouveauMessage m,
                                     UtilisateurCourant u) {
        return messages.envoyer(numero, m, u);
    }

    @GetMapping("/incidents/{numero}/messages")
    public List<MessageVue> lireMessages(@PathVariable String numero, UtilisateurCourant u) {
        return messages.lister(numero, u);
    }

    @PostMapping(path = "/incidents/{numero}/pieces-jointes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public PieceJointeVue ajouterPieceJointe(@PathVariable String numero,
                                             @RequestPart(name = "fichier", required = false) MultipartFile fichier,
                                             UtilisateurCourant u) {
        return piecesJointes.ajouter(numero, fichier, u);
    }

    @GetMapping("/incidents/{numero}/pieces-jointes")
    public List<PieceJointeVue> listerPiecesJointes(@PathVariable String numero, UtilisateurCourant u) {
        return piecesJointes.lister(numero, u);
    }

    @GetMapping("/pieces-jointes/{id}")
    public ResponseEntity<byte[]> telechargerPieceJointe(@PathVariable String id, UtilisateurCourant u) {
        Fichier f = piecesJointes.lire(id, u);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.typeContenu()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(f.nom(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(f.contenu());
    }

    /* ------------------------------------------------------------------ M4, M2, S2 */

    @PostMapping("/incidents/{numero}/audits")
    @ResponseStatus(HttpStatus.CREATED)
    public AuditVue lancerAudit(@PathVariable String numero, @Valid @RequestBody DemandeAudit d, UtilisateurCourant u) {
        return audits.lancer(numero, d, u);
    }

    @GetMapping("/incidents/{numero}/audits")
    public List<AuditVue> listerAudits(@PathVariable String numero, UtilisateurCourant u) {
        return audits.lister(numero, u);
    }

    @GetMapping("/incidents/{numero}/notifications-m2")
    public NotificationM2Vue notificationM2(@PathVariable String numero) {
        return m2.etat(numero);
    }

    @PostMapping("/incidents/{numero}/notifications-m2/renvoi")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public NotificationM2Vue relancerM2(@PathVariable String numero, UtilisateurCourant u) {
        return m2.renvoyer(numero, u);
    }

    @PostMapping("/incidents/{numero}/decisions-s2")
    public DecisionEnregistree decisionS2(@PathVariable String numero, @Valid @RequestBody DemandeDecision d,
                                          UtilisateurCourant u) {
        return decisionsS2.recevoir(numero, d, u);
    }

    /* ------------------------------------------------------------------ recommandations et alertes */

    @PostMapping("/incidents/{numero}/recommandations")
    @ResponseStatus(HttpStatus.CREATED)
    public RecommandationVue recommander(@PathVariable String numero, @Valid @RequestBody NouvelleRecommandation d,
                                         UtilisateurCourant u) {
        return recommandations.ajouter(numero, d, u);
    }

    @PostMapping("/incidents/{numero}/evenements/{evenementId}")
    public EvenementVue rattacher(@PathVariable String numero, @PathVariable String evenementId, UtilisateurCourant u) {
        return evenements.rattacher(numero, evenementId, u);
    }

    @DeleteMapping("/incidents/{numero}/evenements/{evenementId}")
    public EvenementVue detacher(@PathVariable String numero, @PathVariable String evenementId, UtilisateurCourant u) {
        return evenements.detacher(numero, evenementId, u);
    }
}
