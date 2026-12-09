package com.g4.macertsoc.incidents;

import com.g4.macertsoc.commun.Identifiants;
import com.g4.macertsoc.config.MacertProperties;
import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.historique.ServiceHistorique;
import com.g4.macertsoc.incident.ActionIncident;
import com.g4.macertsoc.incident.MachineEtatsIncident;
import com.g4.macertsoc.integration.ClientAuditS4;
import com.g4.macertsoc.persistance.AccesM4;
import com.g4.macertsoc.persistance.depot.AuditM4Depot;
import com.g4.macertsoc.persistance.entite.AuditM4;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.vue.Vues.AuditVue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * F7 · Enquête d'accès M4 (§9.4, §10.3, T22) : l'analyste demande à S4 les accès d'un compte sur une période
 * de 31 jours au plus ; S3 garde au plus 1 000 accès, sans contenu médical. Première action possible
 * après la qualification ({@code QUALIFIE → EN_TRAITEMENT}). Trace interne au CERT.
 */
@Service
public class ServiceAuditsM4 {

    private final ChargeurIncident chargeur;
    private final AuditM4Depot depot;
    private final ClientAuditS4 s4;
    private final Identifiants identifiants;
    private final ServiceHistorique historique;
    private final MacertProperties proprietes;
    private final Clock horloge;

    public ServiceAuditsM4(ChargeurIncident chargeur, AuditM4Depot depot, ClientAuditS4 s4,
                           Identifiants identifiants, ServiceHistorique historique, MacertProperties proprietes,
                           Clock horloge) {
        this.chargeur = chargeur;
        this.depot = depot;
        this.s4 = s4;
        this.identifiants = identifiants;
        this.historique = historique;
        this.proprietes = proprietes;
        this.horloge = horloge;
    }

    public record DemandeAudit(
            @NotBlank(message = "Obligatoire.") @Size(max = 64, message = "64 caractères maximum.") String compteUid,
            @NotNull(message = "Obligatoire.") Instant debut,
            @NotNull(message = "Obligatoire.") Instant fin,
            @NotBlank(message = "Obligatoire.") @Size(max = 1000, message = "1 000 caractères maximum.") String motif) {
    }

    @Transactional
    public AuditVue lancer(String numero, DemandeAudit d, UtilisateurCourant analyste) {
        Incident i = chargeur.chargerPour(numero, analyste);
        MachineEtatsIncident.verifier(ActionIncident.ENQUETER, i.getStatut());
        if (!d.fin().isAfter(d.debut())) {
            throw ApiException.validation("fin", "Doit être postérieure à « debut ».");
        }
        Duration max = proprietes.m4().periodeMax();
        if (Duration.between(d.debut(), d.fin()).compareTo(max) > 0) {
            throw new ApiException(CodeErreur.PERIODE_TROP_LONGUE,
                    "Période d'enquête limitée à " + max.toDays() + " jours.");
        }
        Instant maintenant = horloge.instant();
        if (d.debut().isAfter(maintenant)) {
            throw ApiException.validation("debut", "Ne peut pas être dans le futur.");
        }
        String compte = d.compteUid().trim();
        // S4 ne répond pas : 504 AUDIT_INDISPONIBLE ou 502 AUDIT_ERREUR, rien n'est enregistré
        List<AccesM4> acces = s4.rechercherAcces(compte, d.debut(), d.fin());

        AuditM4 audit = depot.save(new AuditM4(identifiants.audit(), i, compte, d.debut(), d.fin(), d.motif().trim(),
                analyste.uid(), maintenant, acces));
        i.setStatut(MachineEtatsIncident.statutApres(ActionIncident.ENQUETER, i.getStatut(), List.of()));
        i.setModifieLe(maintenant);
        historique.enregistrerActionInterne(i, analyste, "Enquête M4 " + audit.getAuditId() + " sur le compte "
                + compte + " : " + audit.getNbResultats() + " accès");
        return AuditVue.de(audit);
    }

    @Transactional(readOnly = true)
    public List<AuditVue> lister(String numero, UtilisateurCourant analyste) {
        Incident i = chargeur.chargerPour(numero, analyste);
        return depot.findByIncidentIdOrderByLanceLeDesc(i.getId()).stream().map(AuditVue::de).toList();
    }
}
