package com.g4.macertsoc.recommandations;

import com.g4.macertsoc.commun.Identifiants;
import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.erreur.ErreurApi.DetailChamp;
import com.g4.macertsoc.historique.ServiceHistorique;
import com.g4.macertsoc.incident.ActionIncident;
import com.g4.macertsoc.incident.DestinataireType;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.GroupePlateforme;
import com.g4.macertsoc.incident.MachineEtatsIncident;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.StatutRecommandation;
import com.g4.macertsoc.incidents.ChargeurIncident;
import com.g4.macertsoc.pagination.PageReponse;
import com.g4.macertsoc.pagination.Pagination;
import com.g4.macertsoc.persistance.depot.RecommandationDepot;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.Recommandation;
import com.g4.macertsoc.securite.Cloisonnement;
import com.g4.macertsoc.securite.ServiceReferent;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.vue.Vues.RecommandationVue;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Recommandations (F8, §9.5, §12, T24, T26) : l'analyste demande une mesure à un service (référent) ou à un
 * établissement (RSSI) ; le destinataire confirme ou signale un blocage. Chaque changement recalcule le statut
 * de l'incident (§9.7) et s'inscrit dans son historique.
 */
@Service
public class ServiceRecommandations {

    static final Pattern NOM_SERVICE = Pattern.compile("^[a-z0-9][a-z0-9-]{1,63}$");

    private final RecommandationDepot depot;
    private final ChargeurIncident chargeur;
    private final Cloisonnement cloisonnement;
    private final Identifiants identifiants;
    private final ServiceHistorique historique;
    private final Clock horloge;

    public ServiceRecommandations(RecommandationDepot depot, ChargeurIncident chargeur, Cloisonnement cloisonnement,
                                  Identifiants identifiants, ServiceHistorique historique, Clock horloge) {
        this.depot = depot;
        this.chargeur = chargeur;
        this.cloisonnement = cloisonnement;
        this.identifiants = identifiants;
        this.historique = historique;
        this.horloge = horloge;
    }

    /** §9.5. */
    public record NouvelleRecommandation(
            @NotNull(message = "Obligatoire.") DestinataireType destinataireType,
            GroupePlateforme groupe,
            @Size(max = 64, message = "64 caractères maximum.") String service,
            @Size(max = 64, message = "64 caractères maximum.") String etablissementId,
            @NotBlank(message = "Obligatoire.") @Size(max = 1000, message = "1 000 caractères maximum.") String action,
            @Size(max = 1000, message = "1 000 caractères maximum.") String contexte,
            Instant echeance) {
    }

    /** §12.4. */
    public record Confirmation(
            @NotNull(message = "Obligatoire.") StatutRecommandation statut,
            @NotBlank(message = "Obligatoire.") @Size(max = 2000, message = "2 000 caractères maximum.") String commentaire) {
    }

    /** §12.4 : {@code {echeance}}, {@code {action}} ou {@code {statut: ANNULEE, commentaire}}. */
    public record Modification(
            Instant echeance,
            @Size(max = 1000, message = "1 000 caractères maximum.") String action,
            StatutRecommandation statut,
            @Size(max = 2000, message = "2 000 caractères maximum.") String commentaire) {
    }

    public record FiltreRecommandations(GroupePlateforme groupe, String service, StatutRecommandation statut,
                                        Boolean enRetard, String incident) {
    }

    /** §12.5 : échéance par défaut selon la gravité de l'incident. */
    public static Duration delaiParDefaut(Gravite gravite) {
        return switch (gravite) {
            case CRITIQUE -> Duration.ofHours(2);
            case GRAVE -> Duration.ofHours(24);
            case MOYEN -> Duration.ofDays(3);
            case FAIBLE -> Duration.ofDays(7);
        };
    }

    /* ------------------------------------------------------------------ T24 · ajouter */

    @Transactional
    public RecommandationVue ajouter(String numero, NouvelleRecommandation d, UtilisateurCourant analyste) {
        Incident i = chargeur.chargerPour(numero, analyste);
        MachineEtatsIncident.verifier(ActionIncident.RECOMMANDER, i.getStatut());
        Instant maintenant = horloge.instant();
        List<DetailChamp> erreurs = new ArrayList<>();
        if (d.destinataireType() == DestinataireType.GROUPE) {
            if (d.groupe() == null) {
                erreurs.add(new DetailChamp("groupe", "Obligatoire pour un destinataire GROUPE."));
            }
            if (nettoyer(d.service()) == null || !NOM_SERVICE.matcher(d.service().trim()).matches()) {
                erreurs.add(new DetailChamp("service", "Nom de service obligatoire (ex. ms-identite-ins)."));
            }
            if (nettoyer(d.etablissementId()) != null) {
                erreurs.add(new DetailChamp("etablissement_id", "Interdit pour un destinataire GROUPE."));
            }
        } else {
            if (nettoyer(d.etablissementId()) == null) {
                erreurs.add(new DetailChamp("etablissement_id", "Obligatoire pour un destinataire ETABLISSEMENT."));
            }
            if (d.groupe() != null || nettoyer(d.service()) != null) {
                erreurs.add(new DetailChamp("groupe", "groupe et service sont interdits pour un destinataire ETABLISSEMENT."));
            }
        }
        if (d.echeance() != null && !d.echeance().isAfter(maintenant)) {
            erreurs.add(new DetailChamp("echeance", "Doit être dans le futur."));
        }
        if (!erreurs.isEmpty()) {
            throw new ApiException(CodeErreur.VALIDATION_ERROR, "La requête contient des champs invalides.", erreurs);
        }
        Instant echeance = d.echeance() != null ? d.echeance() : maintenant.plus(delaiParDefaut(i.getGravite()));
        Recommandation r = d.destinataireType() == DestinataireType.GROUPE
                ? Recommandation.pourGroupe(identifiants.recommandation(), i, d.groupe(), d.service().trim(),
                d.action().trim(), nettoyer(d.contexte()), echeance, analyste.uid(), maintenant)
                : Recommandation.pourEtablissement(identifiants.recommandation(), i, d.etablissementId().trim(),
                d.action().trim(), nettoyer(d.contexte()), echeance, analyste.uid(), maintenant);
        depot.save(r);
        List<StatutRecommandation> statuts = statutsDe(i);
        i.setStatut(MachineEtatsIncident.statutApres(ActionIncident.RECOMMANDER, i.getStatut(), statuts));
        i.setModifieLe(maintenant);
        historique.enregistrerAction(i, analyste, "Recommandation " + r.getIdentifiant() + " adressée à "
                + destinataire(r) + ", échéance " + echeance);
        return RecommandationVue.de(r, maintenant);
    }

    /* ------------------------------------------------------------------ T26 · lire (cloisonné, §12.2) */

    @Transactional(readOnly = true)
    public PageReponse<RecommandationVue> lister(UtilisateurCourant u, FiltreRecommandations f, Integer page,
                                                 Integer size) {
        Instant maintenant = horloge.instant();
        boolean rssi = u.estDeclarant();
        String etablissement = rssi ? cloisonnement.etablissementActifObligatoire(u) : null;
        List<String> servicesReferent = u.servicesReferent().stream().map(ServiceReferent::service).toList();
        if (!u.estAnalyste() && !rssi && servicesReferent.isEmpty()) {
            throw ApiException.interdit("Aucune recommandation ne vous est destinée.");
        }
        Specification<Recommandation> spec = (r, q, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (!u.estAnalyste()) {
                List<Predicate> perimetre = new ArrayList<>();
                if (!servicesReferent.isEmpty()) {
                    perimetre.add(cb.and(cb.equal(r.get("destinataireType"), DestinataireType.GROUPE),
                            r.get("service").in(servicesReferent)));
                }
                if (etablissement != null) {
                    perimetre.add(cb.and(cb.equal(r.get("destinataireType"), DestinataireType.ETABLISSEMENT),
                            cb.equal(r.get("etablissementId"), etablissement)));
                }
                p.add(cb.or(perimetre.toArray(Predicate[]::new)));
            }
            if (f.groupe() != null) {
                p.add(cb.equal(r.get("groupe"), f.groupe()));
            }
            if (nettoyer(f.service()) != null) {
                p.add(cb.equal(r.get("service"), f.service().trim()));
            }
            if (f.statut() != null) {
                p.add(cb.equal(r.get("statut"), f.statut()));
            }
            if (nettoyer(f.incident()) != null) {
                p.add(cb.equal(r.get("incident").get("numero"), f.incident().trim()));
            }
            if (f.enRetard() != null) {
                Predicate retard = cb.and(cb.equal(r.get("statut"), StatutRecommandation.A_FAIRE),
                        cb.lessThan(r.get("echeance"), maintenant));
                p.add(f.enRetard() ? retard : cb.not(retard));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        var resultat = depot.findAll(spec, Pagination.requete(page, size,
                Sort.by(Sort.Direction.ASC, "echeance").and(Sort.by(Sort.Direction.ASC, "id"))));
        return PageReponse.de(resultat, r -> sansSuivi(RecommandationVue.de(r, maintenant)));
    }

    @Transactional(readOnly = true)
    public RecommandationVue detail(String id, UtilisateurCourant u) {
        Recommandation r = chargerPour(id, u);
        return RecommandationVue.de(r, horloge.instant());
    }

    /* ------------------------------------------------------------------ PATCH (analyste) */

    @Transactional
    public RecommandationVue modifier(String id, Modification m, UtilisateurCourant analyste) {
        Recommandation r = chargerPour(id, analyste);
        Incident i = r.getIncident();
        MachineEtatsIncident.exigerNonTermine(i.getStatut());
        boolean annulation = m.statut() != null;
        boolean edition = m.echeance() != null || nettoyer(m.action()) != null;
        if (annulation == edition) {
            throw ApiException.validation("statut",
                    "Envoyez soit echeance et/ou action, soit statut ANNULEE avec un commentaire.");
        }
        if (!r.getStatut().estOuverte()) {
            throw new ApiException(CodeErreur.TRANSITION_INTERDITE,
                    "La recommandation est " + r.getStatut() + " : elle ne peut plus être modifiée.");
        }
        Instant maintenant = horloge.instant();
        if (annulation) {
            if (m.statut() != StatutRecommandation.ANNULEE) {
                throw ApiException.validation("statut", "Seule la valeur ANNULEE est acceptée ici.");
            }
            if (nettoyer(m.commentaire()) == null) {
                throw ApiException.validation("commentaire", "Obligatoire pour annuler.");
            }
            r.setStatut(StatutRecommandation.ANNULEE);
            r.setCommentaire(m.commentaire().trim());
            historique.enregistrerAction(i, analyste, "Recommandation " + r.getIdentifiant() + " annulée");
        } else {
            List<String> changements = new ArrayList<>();
            if (m.echeance() != null) {
                if (!m.echeance().isAfter(maintenant)) {
                    throw ApiException.validation("echeance", "Doit être dans le futur.");
                }
                r.setEcheance(m.echeance());
                changements.add("échéance " + m.echeance());
            }
            if (nettoyer(m.action()) != null) {
                r.setAction(m.action().trim());
                changements.add("action modifiée");
            }
            if (r.getStatut() == StatutRecommandation.BLOQUEE) {
                // Le destinataire reçoit une nouvelle version : elle redevient à faire
                r.setStatut(StatutRecommandation.A_FAIRE);
                changements.add("à nouveau A_FAIRE");
            }
            historique.enregistrerAction(i, analyste, "Recommandation " + r.getIdentifiant() + " modifiée : "
                    + String.join(", ", changements));
        }
        r.setModifieLe(maintenant);
        recalculer(i, maintenant);
        return RecommandationVue.de(r, maintenant);
    }

    /* ------------------------------------------------------------------ T26 · confirmer ou bloquer */

    @Transactional
    public RecommandationVue confirmer(String id, Confirmation c, UtilisateurCourant destinataire) {
        Recommandation r = chargerPour(id, destinataire);
        Incident i = r.getIncident();
        if (c.statut() != StatutRecommandation.CONFIRMEE && c.statut() != StatutRecommandation.BLOQUEE) {
            throw ApiException.validation("statut", "Valeurs acceptées : CONFIRMEE ou BLOQUEE.");
        }
        if (r.getStatut() == StatutRecommandation.ANNULEE || r.getStatut() == StatutRecommandation.CONFIRMEE) {
            throw new ApiException(CodeErreur.TRANSITION_INTERDITE,
                    "La recommandation est " + r.getStatut() + " : elle ne peut plus être confirmée.");
        }
        MachineEtatsIncident.exigerNonTermine(i.getStatut());
        Instant maintenant = horloge.instant();
        r.setStatut(c.statut());
        r.setCommentaire(c.commentaire().trim());
        r.setConfirmeParUid(destinataire.uid());
        r.setConfirmeLe(maintenant);
        r.setModifieLe(maintenant);
        historique.enregistrerAction(i, destinataire, "Recommandation " + r.getIdentifiant()
                + (c.statut() == StatutRecommandation.CONFIRMEE ? " confirmée" : " bloquée") + " par " + destinataire.uid());
        recalculer(i, maintenant);
        return RecommandationVue.de(r, maintenant);
    }

    /* ------------------------------------------------------------------ outils */

    private Recommandation chargerPour(String id, UtilisateurCourant u) {
        Recommandation r = depot.findByIdentifiant(id).orElseThrow(() -> ApiException.recommandationInconnue(id));
        cloisonnement.verifierAccesRecommandation(u, id,
                r.getDestinataireType() == DestinataireType.GROUPE ? r.getService() : null,
                r.getDestinataireType() == DestinataireType.ETABLISSEMENT ? r.getEtablissementId() : null);
        return r;
    }

    private void recalculer(Incident i, Instant maintenant) {
        StatutIncident avant = i.getStatut();
        StatutIncident apres = MachineEtatsIncident.statutApresRecommandations(avant, statutsDe(i));
        if (apres != avant) {
            i.setStatut(apres);
            i.setModifieLe(maintenant);
            historique.enregistrerAutomatique(i, ServiceHistorique.AUTEUR_SYSTEME_S3, "Statut : " + avant + " → " + apres);
        }
    }

    private List<StatutRecommandation> statutsDe(Incident i) {
        depot.flush();
        return depot.findByIncidentIdOrderByCreeLeAsc(i.getId()).stream().map(Recommandation::getStatut).toList();
    }

    /** La liste ne porte pas le suivi (commentaire, confirmé par, le) : il est au détail (§12.4). */
    private static RecommandationVue sansSuivi(RecommandationVue v) {
        return new RecommandationVue(v.id(), v.incidentNumero(), v.gravite(), v.destinataireType(), v.groupe(),
                v.service(), v.etablissementId(), v.action(), v.contexte(), v.echeance(), v.statut(), v.enRetard(),
                v.creeLe(), v.creePar(), null, null, null);
    }

    private static String destinataire(Recommandation r) {
        return r.getDestinataireType() == DestinataireType.GROUPE
                ? r.getGroupe() + " / " + r.getService()
                : "l'établissement " + r.getEtablissementId();
    }

    private static String nettoyer(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
