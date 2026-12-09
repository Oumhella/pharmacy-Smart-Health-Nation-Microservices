package com.g4.macertsoc.evenements;

import com.g4.macertsoc.commun.Identifiants;
import com.g4.macertsoc.config.MacertProperties;
import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.erreur.CodeErreur;
import com.g4.macertsoc.erreur.ErreurApi.DetailChamp;
import com.g4.macertsoc.historique.ServiceHistorique;
import com.g4.macertsoc.incident.DelaisQualification;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.MachineEtatsIncident;
import com.g4.macertsoc.incident.OrigineIncident;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.TypeEvenement;
import com.g4.macertsoc.incidents.ChargeurIncident;
import com.g4.macertsoc.pagination.PageReponse;
import com.g4.macertsoc.pagination.Pagination;
import com.g4.macertsoc.persistance.depot.EvenementSecuriteDepot;
import com.g4.macertsoc.persistance.depot.IncidentDepot;
import com.g4.macertsoc.persistance.depot.SourceAutoriseeDepot;
import com.g4.macertsoc.persistance.entite.EvenementSecurite;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.SourceAutorisee;
import com.g4.macertsoc.securite.UtilisateurCourant;
import com.g4.macertsoc.vue.Vues.EvenementVue;
import com.g4.macertsoc.vue.Vues.SuiviEvenement;
import jakarta.persistence.criteria.Predicate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Porte commune des alertes de sécurité (§11, T10, T12, T14).
 * <ul>
 *     <li>Contrôles : {@code source = sub} du jeton, source active, type autorisé pour cette source (403),
 *     date de détection ni future ni de plus de 7 jours, cible au format {@code NATURE[:identifiant]} (400) ;</li>
 *     <li>Regroupement (§11.5) : même {@code compte_uid} ou même cible identifiée dans les 2 h, incident non
 *     terminé ; sinon nouvel incident {@code DECLARE} du type du §18.4 ;</li>
 *     <li>L'analyste peut rattacher une alerte à un autre incident, ou la détacher (nouvel incident).</li>
 * </ul>
 * Rien du contenu de l'alerte n'est écrit dans les journaux (§16).
 */
@Service
public class ServiceEvenements {

    static final Pattern CIBLE = Pattern.compile(
            "^(COMPTE|IP|FSE|ALERTE_PUBLIQUE|SCHEMA|ECHANGE|PARTENAIRE|PORTAIL|OFFICINE)(:[^\\s:][^\\p{Cntrl}]{0,180})?$");
    static final Duration RETARD_MAX_DETECTION = Duration.ofDays(7);
    private static final Duration TOLERANCE_HORLOGE = Duration.ofMinutes(5);
    private static final List<StatutIncident> TERMINES = List.of(StatutIncident.CLOS, StatutIncident.FAUSSE_ALERTE);

    private static final Logger log = LoggerFactory.getLogger(ServiceEvenements.class);

    private final EvenementSecuriteDepot evenements;
    private final IncidentDepot incidents;
    private final SourceAutoriseeDepot sources;
    private final ChargeurIncident chargeur;
    private final Identifiants identifiants;
    private final DelaisQualification delais;
    private final ServiceHistorique historique;
    private final MacertProperties proprietes;
    private final Clock horloge;

    public ServiceEvenements(EvenementSecuriteDepot evenements, IncidentDepot incidents, SourceAutoriseeDepot sources,
                             ChargeurIncident chargeur, Identifiants identifiants, DelaisQualification delais,
                             ServiceHistorique historique, MacertProperties proprietes, Clock horloge) {
        this.evenements = evenements;
        this.incidents = incidents;
        this.sources = sources;
        this.chargeur = chargeur;
        this.identifiants = identifiants;
        this.delais = delais;
        this.historique = historique;
        this.proprietes = proprietes;
        this.horloge = horloge;
    }

    /** §11.2. */
    public record Alerte(
            @NotBlank(message = "Obligatoire.") @Size(max = 64, message = "64 caractères maximum.") String source,
            @NotNull(message = "Obligatoire.") TypeEvenement type,
            @NotNull(message = "Obligatoire.") Gravite graviteEstimee,
            @NotNull(message = "Obligatoire.") Instant dateDetection,
            @Size(max = 64, message = "64 caractères maximum.") String compteUid,
            @Size(max = 64, message = "64 caractères maximum.") String etablissementId,
            @NotBlank(message = "Obligatoire.") @Size(max = 200, message = "200 caractères maximum.") String cible,
            @NotBlank(message = "Obligatoire.") @Size(max = 1000, message = "1 000 caractères maximum.") String description,
            @Size(max = 20, message = "20 références au maximum.")
            List<@NotBlank(message = "Référence vide.") @Size(max = 100, message = "100 caractères maximum.") String> references) {
    }

    /** §11.3 : réponse 202. */
    public record AlerteRecue(String evenementId, String incidentId, boolean regroupe) {
    }

    /** Filtres de {@code GET /evenements}. */
    public record FiltreEvenements(String source, Boolean rattache, Instant du, Instant au, String incident) {
    }

    /* ------------------------------------------------------------------ T10 · recevoir, T12 · regrouper */

    @Transactional
    public AlerteRecue recevoir(Alerte a, UtilisateurCourant emetteur) {
        String source = a.source().trim();
        if (!emetteur.service() || !source.equals(emetteur.sub())) {
            throw ApiException.interdit("Le champ source doit être égal au sub du jeton de service.");
        }
        SourceAutorisee s = sources.findByService(source)
                .filter(SourceAutorisee::isActive)
                .orElseThrow(() -> ApiException.interdit("Ce service n'est pas une source autorisée de la porte commune."));
        if (!s.autorise(a.type())) {
            throw ApiException.interdit("Type " + a.type() + " non autorisé pour la source " + source + " (§11.4).");
        }
        Instant maintenant = horloge.instant();
        List<DetailChamp> erreurs = new ArrayList<>();
        if (a.dateDetection().isAfter(maintenant.plus(TOLERANCE_HORLOGE))) {
            erreurs.add(new DetailChamp("date_detection", "Ne peut pas être dans le futur."));
        } else if (a.dateDetection().isBefore(maintenant.minus(RETARD_MAX_DETECTION))) {
            erreurs.add(new DetailChamp("date_detection", "Plus de 7 jours dans le passé."));
        }
        String cible = a.cible().trim();
        if (!CIBLE.matcher(cible).matches()) {
            erreurs.add(new DetailChamp("cible", "Format NATURE ou NATURE:identifiant, NATURE parmi "
                    + "COMPTE, IP, FSE, ALERTE_PUBLIQUE, SCHEMA, ECHANGE, PARTENAIRE, PORTAIL, OFFICINE."));
        }
        if (!erreurs.isEmpty()) {
            throw new ApiException(CodeErreur.VALIDATION_ERROR, "La requête contient des champs invalides.", erreurs);
        }

        String compte = nettoyer(a.compteUid());
        Optional<Incident> existant = incidentARejoindre(compte, cible, maintenant);
        Incident incident = existant.orElseGet(() -> creerIncident(a.type(), a.graviteEstimee(),
                nettoyer(a.etablissementId()), compte, cible, source, a.dateDetection(), a.description().trim(),
                maintenant));
        boolean regroupe = existant.isPresent();
        EvenementSecurite e = evenements.save(new EvenementSecurite(identifiants.evenement(), source, a.type(),
                a.graviteEstimee(), a.dateDetection().isAfter(maintenant) ? maintenant : a.dateDetection(), maintenant,
                compte, nettoyer(a.etablissementId()), cible, a.description().trim(),
                a.references() == null ? List.of() : a.references().stream().map(String::trim).toList(),
                incident, regroupe));
        // Un regroupement ne modifie pas la ligne de l'incident : deux alertes simultanées sur le même incident
        // ne doivent jamais se gêner (un 409 ferait perdre l'alerte, l'émetteur ne renvoyant pas après un 409).
        historique.enregistrerAutomatiqueInterne(incident, ServiceHistorique.AUTEUR_SYSTEME_S3, "Alerte "
                + e.getEvenementId() + (regroupe ? " regroupée (" : " reçue (") + source + ", " + a.type() + ")");
        // Même raison : mise à jour directe, sans incrémenter la version de la source
        sources.noterDerniereAlerte(source, maintenant);
        log.info("Alerte {} de {} ({}) -> incident {}{}", e.getEvenementId(), source, a.type(),
                incident.getNumero(), regroupe ? " (regroupée)" : "");
        return new AlerteRecue(e.getEvenementId(), incident.getNumero(), regroupe);
    }

    /** §11.5 : la plus récente des alertes liées (même compte ou même cible identifiée) dans la fenêtre. */
    private Optional<Incident> incidentARejoindre(String compte, String cible, Instant maintenant) {
        Instant depuis = maintenant.minus(proprietes.regroupementFenetre());
        Optional<EvenementSecurite> parCompte = compte == null ? Optional.empty()
                : evenements.findFirstByCompteUidAndRecuLeAfterAndIncidentStatutNotInOrderByRecuLeDesc(
                        compte, depuis, TERMINES);
        Optional<EvenementSecurite> parCible = !cible.contains(":") ? Optional.empty()
                : evenements.findFirstByCibleAndRecuLeAfterAndIncidentStatutNotInOrderByRecuLeDesc(
                        cible, depuis, TERMINES);
        return Stream.of(parCompte, parCible).flatMap(Optional::stream)
                .max(Comparator.comparing(EvenementSecurite::getRecuLe))
                .map(EvenementSecurite::getIncident);
    }

    private Incident creerIncident(TypeEvenement type, Gravite gravite, String etablissement, String compte,
                                   String cible, String source, Instant dateDetection, String description,
                                   Instant maintenant) {
        String titre = tronquer(libelle(type) + " signalé par " + source, 200);
        Incident i = new Incident(identifiants.incident(), type.typeIncidentParDefaut(), titre, description, gravite,
                OrigineIncident.ALERTE, etablissement, null,
                dateDetection.isAfter(maintenant) ? maintenant : dateDetection, maintenant,
                delais.echeance(gravite, maintenant), maintenant);
        i.setCompteUid(compte);
        i.setCible(cible);
        incidents.save(i);
        historique.enregistrerAutomatique(i, ServiceHistorique.AUTEUR_SYSTEME_S3,
                "Incident ouvert automatiquement sur alerte de " + source + " · délai de qualification "
                        + delais.delai(gravite).toMinutes() + " min");
        return i;
    }

    /* ------------------------------------------------------------------ lecture */

    @Transactional(readOnly = true)
    public PageReponse<EvenementVue> lister(FiltreEvenements f, Integer page, Integer size) {
        if (f.du() != null && f.au() != null && f.du().isAfter(f.au())) {
            throw ApiException.validation("du", "Doit précéder « au ».");
        }
        Specification<EvenementSecurite> spec = (r, q, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (nettoyer(f.source()) != null) {
                p.add(cb.equal(r.get("source"), f.source().trim()));
            }
            if (f.rattache() != null) {
                p.add(cb.equal(r.get("regroupe"), f.rattache()));
            }
            if (f.du() != null) {
                p.add(cb.greaterThanOrEqualTo(r.get("recuLe"), f.du()));
            }
            if (f.au() != null) {
                p.add(cb.lessThan(r.get("recuLe"), f.au()));
            }
            if (nettoyer(f.incident()) != null) {
                p.add(cb.equal(r.get("incident").get("numero"), f.incident().trim()));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
        var resultat = evenements.findAll(spec, Pagination.requete(page, size,
                Sort.by(Sort.Direction.DESC, "recuLe").and(Sort.by(Sort.Direction.DESC, "id"))));
        return PageReponse.de(resultat, EvenementVue::de);
    }

    /** Analyste : détail complet ; source : suivi de <b>ses</b> alertes seulement (sinon 404). */
    @Transactional(readOnly = true)
    public Object lire(String evenementId, UtilisateurCourant u) {
        if (u.estAnalyste()) {
            return EvenementVue.de(evenements.findByEvenementId(evenementId).orElseThrow(() -> inconnu(evenementId)));
        }
        if (u.service()) {
            return SuiviEvenement.de(evenements.findByEvenementIdAndSource(evenementId, u.sub())
                    .orElseThrow(() -> inconnu(evenementId)));
        }
        throw inconnu(evenementId);
    }

    /* ------------------------------------------------------------------ T14 · rattacher, détacher (§9.8) */

    @Transactional
    public EvenementVue rattacher(String numero, String evenementId, UtilisateurCourant analyste) {
        Incident cible = chargeur.chargerPour(numero, analyste);
        MachineEtatsIncident.exigerNonTermine(cible.getStatut());
        EvenementSecurite e = evenements.findByEvenementId(evenementId).orElseThrow(() -> inconnu(evenementId));
        Incident actuel = e.getIncident();
        if (actuel.getId().equals(cible.getId())) {
            return EvenementVue.de(e);
        }
        if (actuel.getStatut().estTermine()) {
            throw new ApiException(CodeErreur.TRANSITION_INTERDITE, "L'alerte appartient à l'incident "
                    + actuel.getNumero() + ", déjà terminé (" + actuel.getStatut() + ") : elle ne peut plus le quitter.");
        }
        Instant maintenant = horloge.instant();
        e.setIncident(cible);
        e.setRegroupe(true);
        cible.setModifieLe(maintenant);
        actuel.setModifieLe(maintenant);
        historique.enregistrerActionInterne(actuel, analyste,
                "Alerte " + evenementId + " déplacée vers l'incident " + cible.getNumero());
        historique.enregistrerActionInterne(cible, analyste,
                "Alerte " + evenementId + " rattachée depuis l'incident " + actuel.getNumero());
        return EvenementVue.de(e);
    }

    @Transactional
    public EvenementVue detacher(String numero, String evenementId, UtilisateurCourant analyste) {
        Incident actuel = chargeur.chargerPour(numero, analyste);
        EvenementSecurite e = evenements.findByEvenementId(evenementId)
                .filter(x -> x.getIncident().getId().equals(actuel.getId()))
                .orElseThrow(() -> inconnu(evenementId));
        MachineEtatsIncident.exigerNonTermine(actuel.getStatut());
        Instant maintenant = horloge.instant();
        Incident nouveau = creerIncident(e.getType(), e.getGraviteEstimee(), e.getEtablissementId(), e.getCompteUid(),
                e.getCible(), e.getSource(), e.getDateDetection(), e.getDescription(), maintenant);
        e.setIncident(nouveau);
        e.setRegroupe(false);
        actuel.setModifieLe(maintenant);
        historique.enregistrerActionInterne(actuel, analyste,
                "Alerte " + evenementId + " détachée vers le nouvel incident " + nouveau.getNumero());
        historique.enregistrerActionInterne(nouveau, analyste,
                "Incident créé par détachement de l'alerte " + evenementId + " de l'incident " + actuel.getNumero());
        return EvenementVue.de(e);
    }

    /* ------------------------------------------------------------------ outils */

    private static ApiException inconnu(String evenementId) {
        return new ApiException(CodeErreur.RESSOURCE_INCONNUE, "Alerte inconnue : " + evenementId + ".");
    }

    static String libelle(TypeEvenement type) {
        String s = type.name().replace('_', ' ').toLowerCase();
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String nettoyer(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String tronquer(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}
