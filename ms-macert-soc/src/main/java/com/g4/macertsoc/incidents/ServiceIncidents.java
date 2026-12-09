package com.g4.macertsoc.incidents;

import com.g4.macertsoc.commun.Identifiants;
import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.erreur.ErreurApi.DetailChamp;
import com.g4.macertsoc.historique.ServiceHistorique;
import com.g4.macertsoc.incident.ActionIncident;
import com.g4.macertsoc.incident.DelaisQualification;
import com.g4.macertsoc.incident.DestinataireType;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.MachineEtatsIncident;
import com.g4.macertsoc.incident.OrigineIncident;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.StatutNotificationM2;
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
import com.g4.macertsoc.integration.ClientComptesG1;
import com.g4.macertsoc.m2.ServiceM2;
import com.g4.macertsoc.pagination.PageReponse;
import com.g4.macertsoc.pagination.Pagination;
import com.g4.macertsoc.persistance.depot.AuditM4Depot;
import com.g4.macertsoc.persistance.depot.DecisionS2RecueDepot;
import com.g4.macertsoc.persistance.depot.EvenementSecuriteDepot;
import com.g4.macertsoc.persistance.depot.IncidentDepot;
import com.g4.macertsoc.persistance.depot.MessageIncidentDepot;
import com.g4.macertsoc.persistance.depot.PieceJointeDepot;
import com.g4.macertsoc.persistance.depot.RecommandationDepot;
import com.g4.macertsoc.persistance.entite.DecisionS2Recue;
import com.g4.macertsoc.persistance.entite.EvenementSecurite;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.Recommandation;
import com.g4.macertsoc.securite.Cloisonnement;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.vue.Vues;
import com.g4.macertsoc.vue.Vues.AuditVue;
import com.g4.macertsoc.vue.Vues.ClotureVue;
import com.g4.macertsoc.vue.Vues.DecisionS2Vue;
import com.g4.macertsoc.vue.Vues.IncidentDetail;
import com.g4.macertsoc.vue.Vues.IncidentResume;
import com.g4.macertsoc.vue.Vues.MessageVue;
import com.g4.macertsoc.vue.Vues.PieceJointeVue;
import com.g4.macertsoc.vue.Vues.RecommandationVue;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Cycle de vie d'un incident (F1 à F5, F10, §9.2 à §9.8) : déclaration par le RSSI, lecture cloisonnée,
 * assignation, qualification (avec M2), fausse alerte, clôture, et repérage des retards de qualification.
 */
@Service
public class ServiceIncidents {

    private static final Logger log = LoggerFactory.getLogger(ServiceIncidents.class);
    /** Tolérance d'horloge entre le poste du RSSI et S3 pour {@code date_detection}. */
    private static final Duration TOLERANCE_HORLOGE = Duration.ofMinutes(5);

    /** Tris acceptés par {@code GET /incidents?sort=champ,asc|desc} (noms de l'API → attributs JPA). */
    private static final Map<String, String> TRIS = Map.of(
            "date_declaration", "dateDeclaration",
            "echeance_qualification", "echeanceQualification",
            "date_qualification", "dateQualification",
            "statut", "statut",
            "numero", "numero");

    private final IncidentDepot incidents;
    private final ChargeurIncident chargeur;
    private final Cloisonnement cloisonnement;
    private final Identifiants identifiants;
    private final DelaisQualification delais;
    private final ServiceHistorique historique;
    private final ServiceM2 m2;
    private final ClientComptesG1 comptes;
    private final EvenementSecuriteDepot evenements;
    private final DecisionS2RecueDepot decisions;
    private final MessageIncidentDepot messages;
    private final AuditM4Depot audits;
    private final PieceJointeDepot piecesJointes;
    private final RecommandationDepot recommandations;
    private final Clock horloge;

    public ServiceIncidents(IncidentDepot incidents, ChargeurIncident chargeur, Cloisonnement cloisonnement,
                            Identifiants identifiants, DelaisQualification delais, ServiceHistorique historique,
                            ServiceM2 m2, ClientComptesG1 comptes, EvenementSecuriteDepot evenements,
                            DecisionS2RecueDepot decisions, MessageIncidentDepot messages, AuditM4Depot audits,
                            PieceJointeDepot piecesJointes, RecommandationDepot recommandations, Clock horloge) {
        this.incidents = incidents;
        this.chargeur = chargeur;
        this.cloisonnement = cloisonnement;
        this.identifiants = identifiants;
        this.delais = delais;
        this.historique = historique;
        this.m2 = m2;
        this.comptes = comptes;
        this.evenements = evenements;
        this.decisions = decisions;
        this.messages = messages;
        this.audits = audits;
        this.piecesJointes = piecesJointes;
        this.recommandations = recommandations;
        this.horloge = horloge;
    }

    /* ------------------------------------------------------------------ T9 · déclarer (§9.2) */

    @Transactional
    public DeclarationCreee declarer(Declaration d, UtilisateurCourant rssi) {
        String etablissement = cloisonnement.etablissementActifObligatoire(rssi);
        Instant maintenant = horloge.instant();
        List<DetailChamp> erreurs = new ArrayList<>();
        if (d.dateDetection().isAfter(maintenant.plus(TOLERANCE_HORLOGE))) {
            erreurs.add(new DetailChamp("date_detection", "Ne peut pas être dans le futur."));
        }
        if (aTexte(d.iaId()) && d.type() != TypeIncident.INCIDENT_IA) {
            erreurs.add(new DetailChamp("ia_id", "Accepté uniquement pour le type INCIDENT_IA."));
        }
        exigerSansErreur(erreurs);

        Incident incident = new Incident(identifiants.incident(), d.type(), d.titre().trim(), d.description().trim(),
                d.graviteEstimee(), OrigineIncident.DECLARATION, etablissement, rssi.uid(),
                d.dateDetection().isAfter(maintenant) ? maintenant : d.dateDetection(), maintenant,
                delais.echeance(d.graviteEstimee(), maintenant), maintenant);
        incident.setIaId(nettoyer(d.iaId()));
        incident.setPerimetre(nettoyer(d.perimetre()));
        incidents.save(incident);
        historique.enregistrerAction(incident, rssi, "Incident déclaré (" + d.type() + ", gravité estimée "
                + d.graviteEstimee() + ")");
        historique.enregistrerAutomatique(incident, ServiceHistorique.AUTEUR_SYSTEME_S3,
                "Délai de qualification : " + minutes(delais.delai(d.graviteEstimee())) + " min");
        log.info("Incident {} déclaré par l'établissement {}", incident.getNumero(), etablissement);
        return new DeclarationCreee(incident.getNumero(), incident.getStatut(), etablissement,
                incident.getDateDeclaration(), incident.getEcheanceQualification());
    }

    /* ------------------------------------------------------------------ T11 · consulter */

    @Transactional(readOnly = true)
    public PageReponse<IncidentResume> lister(UtilisateurCourant u, FiltreIncidents f, Integer page, Integer size,
                                              String tri) {
        // Supervision M2 de l'administration (lecture seule) : uniquement les incidents soumis à M2
        boolean supervisionM2 = u.estAdministrateur() && !u.estAnalyste() && !u.estDeclarant();
        if (supervisionM2 && !Boolean.TRUE.equals(f.m2())) {
            throw ApiException.interdit("L'administration ne voit que les incidents soumis à M2 (m2=true).");
        }
        String etablissementImpose = supervisionM2 ? null : cloisonnement.etablissementImpose(u).orElse(null);
        if (etablissementImpose != null && aTexte(f.etablissement()) && !etablissementImpose.equals(f.etablissement())) {
            throw ApiException.interdit("Vous ne voyez que les incidents de votre établissement actif.");
        }
        if (f.du() != null && f.au() != null && f.du().isAfter(f.au())) {
            throw ApiException.validation("du", "Doit précéder « au ».");
        }
        String etablissement = etablissementImpose != null ? etablissementImpose : nettoyer(f.etablissement());
        Instant maintenant = horloge.instant();
        Specification<Incident> spec = (racine, requete, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (f.statut() != null) {
                p.add(cb.equal(racine.get("statut"), f.statut()));
            }
            if (f.gravite() != null) {
                p.add(cb.equal(racine.get("gravite"), f.gravite()));
            }
            if (f.type() != null) {
                p.add(cb.equal(racine.get("type"), f.type()));
            }
            if (etablissement != null) {
                p.add(cb.equal(racine.get("etablissementId"), etablissement));
            }
            if (f.du() != null) {
                p.add(cb.greaterThanOrEqualTo(racine.get("dateDeclaration"), f.du()));
            }
            if (f.au() != null) {
                p.add(cb.lessThan(racine.get("dateDeclaration"), f.au()));
            }
            if (aTexte(f.analyste())) {
                p.add(cb.equal(racine.get("analysteUid"), f.analyste().trim()));
            }
            if (f.m2() != null) {
                Predicate m2 = cb.notEqual(racine.get("statutNotificationM2"), StatutNotificationM2.NON_APPLICABLE);
                p.add(f.m2() ? m2 : cb.not(m2));
            }
            if (f.enRetard() != null) {
                Predicate retard = cb.or(cb.isTrue(racine.get("enRetard")), cb.and(
                        cb.equal(racine.get("statut"), StatutIncident.DECLARE),
                        cb.lessThan(racine.get("echeanceQualification"), maintenant)));
                p.add(f.enRetard() ? retard : cb.not(retard));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        var pageIncidents = incidents.findAll(spec, Pagination.requete(page, size, tri(tri)));
        return PageReponse.de(pageIncidents, i -> IncidentResume.de(i, maintenant));
    }

    @Transactional(readOnly = true)
    public IncidentDetail detail(String numero, UtilisateurCourant u) {
        Incident i = chargeur.chargerPour(numero, u);
        Instant maintenant = horloge.instant();
        boolean cert = u.estAnalyste();
        List<DecisionS2Recue> listeDecisions = decisions.findByIncidentIdOrderByDateDecisionDesc(i.getId());
        List<Recommandation> recos = recommandations.findByIncidentIdOrderByCreeLeAsc(i.getId()).stream()
                .filter(r -> cert || (r.getDestinataireType() == DestinataireType.ETABLISSEMENT
                        && Objects.equals(r.getEtablissementId(), u.etablissementActif())))
                .toList();
        return new IncidentDetail(
                i.getNumero(), i.getType(), i.getTitre(), i.getDescription(), i.getGravite(), i.getGraviteEstimee(),
                i.getStatut(), i.getEtablissementId(), i.getOrigine(), i.getDeclarantUid(), i.getDateDetection(),
                i.getDateDeclaration(), i.getEcheanceQualification(), Vues.enRetard(i, maintenant),
                i.getDateQualification(), i.getAnalysteUid(), i.getIaId(), i.getCertificatId(), i.getPerimetre(),
                cert ? i.getCompteUid() : null, cert ? i.getCible() : null, i.getJustification(),
                // Alertes techniques, enquêtes M4 et suivi M2 : réservés au CERT (§9.8, §16)
                cert ? evenements.findByIncidentIdOrderByRecuLeAsc(i.getId()).stream()
                        .map(EvenementSecurite::getEvenementId).toList() : List.of(),
                cert ? m2.etat(i) : null,
                listeDecisions.isEmpty() ? null : listeDecisions.get(0).getDecision(),
                listeDecisions.stream().map(DecisionS2Vue::de).toList(),
                historique.listerPour(i, u),
                messages.findByIncidentIdOrderByCreeLeAsc(i.getId()).stream().map(MessageVue::de).toList(),
                cert ? audits.findByIncidentIdOrderByLanceLeDesc(i.getId()).stream().map(AuditVue::de).toList()
                        : List.of(),
                piecesJointes.findByIncidentIdOrderByAjouteeLeAsc(i.getId()).stream().map(PieceJointeVue::de).toList(),
                recos.stream().map(r -> RecommandationVue.de(r, maintenant)).toList(),
                ClotureVue.de(i));
    }

    /* ------------------------------------------------------------------ T13 · assigner (§9.8, D23) */

    @Transactional
    public AssignationFaite assigner(String numero, Assignation demande, UtilisateurCourant analyste) {
        Incident i = chargeur.chargerPour(numero, analyste);
        MachineEtatsIncident.verifier(ActionIncident.ASSIGNER, i.getStatut());
        String cible = demande == null || !aTexte(demande.analysteUid()) ? analyste.uid() : demande.analysteUid().trim();
        if (!cible.equals(analyste.uid())) {
            // Assignation à un autre analyste : vérifiée chez G1 (502 IDENTITE_INDISPONIBLE si G1 ne répond pas)
            var compte = comptes.lireCompte(cible, "ANALYSTE_CERT");
            if (compte.isEmpty()) {
                throw ApiException.validation("analyste_uid", "Compte inconnu chez G1.");
            }
            if (!compte.get().estActif() || !compte.get().aLeRole("ANALYSTE_CERT")) {
                throw ApiException.validation("analyste_uid", "Le compte doit être ACTIF et porter le rôle ANALYSTE_CERT.");
            }
        }
        if (cible.equals(i.getAnalysteUid())) {
            return new AssignationFaite(i.getNumero(), i.getStatut(), cible);
        }
        String precedent = i.getAnalysteUid();
        i.setAnalysteUid(cible);
        i.setModifieLe(horloge.instant());
        historique.enregistrerAction(i, analyste, precedent == null
                ? "Incident assigné à l'analyste " + cible
                : "Incident réassigné de l'analyste " + precedent + " à l'analyste " + cible);
        return new AssignationFaite(i.getNumero(), i.getStatut(), cible);
    }

    /* ------------------------------------------------------------------ T15 · qualifier (§9.3, M2) */

    @Transactional
    public QualificationFaite qualifier(String numero, Qualification q, UtilisateurCourant analyste) {
        Incident i = chargeur.chargerPour(numero, analyste);
        MachineEtatsIncident.verifier(ActionIncident.QUALIFIER, i.getStatut());
        boolean ia = q.type() == TypeIncident.INCIDENT_IA;
        List<DetailChamp> erreurs = new ArrayList<>();
        if (!ia && aTexte(q.iaId())) {
            erreurs.add(new DetailChamp("ia_id", "Accepté uniquement pour le type INCIDENT_IA."));
        }
        if (!ia && aTexte(q.certificatId())) {
            erreurs.add(new DetailChamp("certificat_id", "Accepté uniquement pour le type INCIDENT_IA."));
        }
        exigerSansErreur(erreurs);

        Instant maintenant = horloge.instant();
        i.setType(q.type());
        i.setGravite(q.gravite());
        i.setIaId(ia ? (aTexte(q.iaId()) ? q.iaId().trim() : i.getIaId()) : null);
        i.setCertificatId(ia ? nettoyer(q.certificatId()) : null);
        if (aTexte(q.perimetre())) {
            i.setPerimetre(q.perimetre().trim());
        }
        i.setJustification(q.justification().trim());
        i.setDateQualification(maintenant);
        if (maintenant.isAfter(i.getEcheanceQualification())) {
            i.setEnRetard(true);
        }
        if (i.getAnalysteUid() == null) {
            i.setAnalysteUid(analyste.uid());
        }
        i.setStatut(MachineEtatsIncident.statutApres(ActionIncident.QUALIFIER, i.getStatut(), List.of()));
        i.setModifieLe(maintenant);
        historique.enregistrerAction(i, analyste, "Incident qualifié : " + q.type() + ", gravité " + q.gravite()
                + (i.isEnRetard() ? " (hors délai)" : " (dans le délai)"));
        StatutNotificationM2 notification = m2.planifier(i);
        return new QualificationFaite(i.getNumero(), i.getStatut(), notification);
    }

    /* ------------------------------------------------------------------ T19 · fausse alerte */

    @Transactional
    public StatutChange classerFausseAlerte(String numero, FausseAlerte demande, UtilisateurCourant analyste) {
        Incident i = chargeur.chargerPour(numero, analyste);
        MachineEtatsIncident.verifier(ActionIncident.CLASSER_FAUSSE_ALERTE, i.getStatut());
        Instant maintenant = horloge.instant();
        i.setJustification(demande.justification().trim());
        i.setStatut(StatutIncident.FAUSSE_ALERTE);
        i.setDateCloture(maintenant);
        i.setModifieLe(maintenant);
        if (i.getAnalysteUid() == null) {
            i.setAnalysteUid(analyste.uid());
        }
        historique.enregistrerAction(i, analyste, "Incident classé fausse alerte");
        return new StatutChange(i.getNumero(), i.getStatut(), maintenant);
    }

    /* ------------------------------------------------------------------ T25 · clôturer (§9.6) */

    @Transactional
    public StatutChange cloturer(String numero, Cloture c, UtilisateurCourant analyste) {
        Incident i = chargeur.chargerPour(numero, analyste);
        List<Recommandation> recos = recommandations.findByIncidentIdOrderByCreeLeAsc(i.getId());
        MachineEtatsIncident.verifier(ActionIncident.CLOTURER, i.getStatut(),
                recos.stream().map(Recommandation::getStatut).toList());
        Instant maintenant = horloge.instant();
        i.setCauseRacine(c.causeRacine().trim());
        i.setMesures(c.mesures().trim());
        i.setLecons(nettoyer(c.lecons()));
        i.setNotificationCndp(c.notificationCndp());
        i.setSignalementMacertNational(c.signalementMacertNational());
        i.setStatut(StatutIncident.CLOS);
        i.setDateCloture(maintenant);
        i.setModifieLe(maintenant);
        historique.enregistrerAction(i, analyste, "Incident clôturé"
                + (c.notificationCndp() ? " · avis CNDP" : "")
                + (c.signalementMacertNational() ? " · signalé au maCERT national" : ""));
        return new StatutChange(i.getNumero(), i.getStatut(), maintenant);
    }

    /* ------------------------------------------------------------------ T17 · retards de qualification (F5) */

    /** Pose le drapeau « en retard » sur les incidents encore DECLARE après leur échéance ; renvoie leur nombre. */
    @Transactional
    public int marquerRetards() {
        Instant maintenant = horloge.instant();
        List<Incident> enRetard = incidents.findByStatutAndEnRetardFalseAndEcheanceQualificationBefore(
                StatutIncident.DECLARE, maintenant);
        for (Incident i : enRetard) {
            i.setEnRetard(true);
            i.setModifieLe(maintenant);
            historique.enregistrerAutomatique(i, ServiceHistorique.AUTEUR_SYSTEME_S3,
                    "Délai de qualification dépassé (échéance " + i.getEcheanceQualification() + ")");
        }
        if (!enRetard.isEmpty()) {
            log.warn("{} incident(s) non qualifié(s) dans le délai", enRetard.size());
        }
        return enRetard.size();
    }

    /* ------------------------------------------------------------------ outils */

    /** Filtres de {@code GET /incidents}. */
    public record FiltreIncidents(StatutIncident statut, Gravite gravite, TypeIncident type, String etablissement,
                                  Instant du, Instant au, String analyste, Boolean enRetard, Boolean m2) {
    }

    static Sort tri(String tri) {
        if (tri == null || tri.isBlank()) {
            return Sort.by(Sort.Direction.DESC, "dateDeclaration");
        }
        String[] parties = tri.split(",");
        String attribut = TRIS.get(parties[0].trim());
        if (attribut == null) {
            throw ApiException.validation("sort", "Tri possible sur : " + String.join(", ", TRIS.keySet().stream().sorted().toList()) + ".");
        }
        Sort.Direction sens = Sort.Direction.DESC;
        if (parties.length > 1) {
            sens = Sort.Direction.fromOptionalString(parties[1].trim())
                    .orElseThrow(() -> ApiException.validation("sort", "Sens attendu : asc ou desc."));
        }
        return Sort.by(sens, attribut).and(Sort.by(Sort.Direction.DESC, "id"));
    }

    static void exigerSansErreur(List<DetailChamp> erreurs) {
        if (!erreurs.isEmpty()) {
            throw new ApiException(CodeErreur.VALIDATION_ERROR, "La requête contient des champs invalides.", erreurs);
        }
    }

    static boolean aTexte(String s) {
        return s != null && !s.isBlank();
    }

    static String nettoyer(String s) {
        return aTexte(s) ? s.trim() : null;
    }

    private static long minutes(Duration d) {
        return d.toMinutes();
    }
}
