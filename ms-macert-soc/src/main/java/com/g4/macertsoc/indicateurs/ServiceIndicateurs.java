package com.g4.macertsoc.indicateurs;

import com.g4.macertsoc.erreur.ApiException;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.StatutNotificationM2;
import com.g4.macertsoc.incident.StatutRecommandation;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.persistance.depot.AuditM4Depot;
import com.g4.macertsoc.persistance.depot.IncidentDepot;
import com.g4.macertsoc.persistance.depot.RecommandationDepot;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.Recommandation;
import com.g4.macertsoc.securite.Cloisonnement;
import com.g4.macertsoc.securite.UtilisateurCourant;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * F12 · Indicateurs de pilotage et de conformité (loi 05-20) sur une période ({@code GET /indicateurs}, T27).
 * Un RSSI ne voit que son établissement actif ; l'analyste et l'administrateur ont la vue nationale.
 * Aucune donnée médicale ni nominative : seulement des comptages.
 */
@Service
public class ServiceIndicateurs {

    static final Duration PERIODE_PAR_DEFAUT = Duration.ofDays(30);
    static final Duration PERIODE_MAX = Duration.ofDays(366);
    public static final String NATIONAL = "NATIONAL";

    private final IncidentDepot incidents;
    private final RecommandationDepot recommandations;
    private final AuditM4Depot audits;
    private final Cloisonnement cloisonnement;
    private final Clock horloge;

    public ServiceIndicateurs(IncidentDepot incidents, RecommandationDepot recommandations, AuditM4Depot audits,
                              Cloisonnement cloisonnement, Clock horloge) {
        this.incidents = incidents;
        this.recommandations = recommandations;
        this.audits = audits;
        this.cloisonnement = cloisonnement;
        this.horloge = horloge;
    }

    public record Periode(Instant du, Instant au) {
    }

    public record Qualification(long qualifies, long dansDelai, Double tauxDansDelaiPct,
                                Long delaiMoyenMinutes, long nonQualifiesHorsDelai) {
    }

    public record SuiviRecommandations(long total, long aFaire, long enRetard, long bloquees, long confirmees,
                                       long annulees, Double tauxConfirmationPct) {
    }

    public record Obligations(long avisCndp, long signalementsMacertNational, long notificationsM2,
                              long notificationsM2Acquittees, long enquetesM4) {
    }

    public record Indicateurs(
            Instant du, Instant au, String perimetre, Instant genereLe,
            long incidents, long critiques, long faussesAlertes,
            Map<Gravite, Long> parGravite, Map<TypeIncident, Long> parType, Map<StatutIncident, Long> parStatut,
            Map<String, Long> parEtablissement, Qualification qualification,
            SuiviRecommandations recommandations, Obligations obligations) {
    }

    /** Résultat complet : indicateurs et incidents de la période (pour le rapport PDF). */
    public record Calcul(Indicateurs indicateurs, List<Incident> incidents) {
    }

    @Transactional(readOnly = true)
    public Indicateurs calculer(Instant du, Instant au, UtilisateurCourant u) {
        return calculerAvecDetail(du, au, u).indicateurs();
    }

    @Transactional(readOnly = true)
    public Calcul calculerAvecDetail(Instant du, Instant au, UtilisateurCourant u) {
        Instant maintenant = horloge.instant();
        Periode p = periode(du, au, maintenant);
        String etablissement = !u.estAnalyste() && !u.estAdministrateur()
                ? cloisonnement.etablissementActifObligatoire(u) : null;

        Specification<Incident> spec = (r, q, cb) -> {
            List<Predicate> c = new ArrayList<>();
            c.add(cb.greaterThanOrEqualTo(r.get("dateDeclaration"), p.du()));
            c.add(cb.lessThanOrEqualTo(r.get("dateDeclaration"), p.au()));
            if (etablissement != null) {
                c.add(cb.equal(r.get("etablissementId"), etablissement));
            }
            return cb.and(c.toArray(Predicate[]::new));
        };
        List<Incident> liste = incidents.findAll(spec, Sort.by(Sort.Direction.ASC, "dateDeclaration"));

        Map<Gravite, Long> parGravite = new EnumMap<>(Gravite.class);
        for (Gravite g : Gravite.values()) {
            parGravite.put(g, 0L);
        }
        Map<TypeIncident, Long> parType = new EnumMap<>(TypeIncident.class);
        for (TypeIncident t : TypeIncident.values()) {
            parType.put(t, 0L);
        }
        Map<StatutIncident, Long> parStatut = new EnumMap<>(StatutIncident.class);
        for (StatutIncident s : StatutIncident.values()) {
            parStatut.put(s, 0L);
        }
        Map<String, Long> parEtablissement = new TreeMap<>();
        long qualifies = 0;
        long dansDelai = 0;
        long cumulMinutes = 0;
        long horsDelaiNonQualifies = 0;
        long cndp = 0;
        long signalements = 0;
        long m2 = 0;
        long m2Acquittees = 0;
        for (Incident i : liste) {
            parGravite.merge(i.getGravite(), 1L, Long::sum);
            parType.merge(i.getType(), 1L, Long::sum);
            parStatut.merge(i.getStatut(), 1L, Long::sum);
            parEtablissement.merge(i.getEtablissementId() == null ? "NON_RENSEIGNE" : i.getEtablissementId(), 1L, Long::sum);
            if (i.getDateQualification() != null) {
                qualifies++;
                if (!i.getDateQualification().isAfter(i.getEcheanceQualification())) {
                    dansDelai++;
                }
                cumulMinutes += Duration.between(i.getDateDeclaration(), i.getDateQualification()).toMinutes();
            } else if (i.getStatut() == StatutIncident.DECLARE && maintenant.isAfter(i.getEcheanceQualification())) {
                horsDelaiNonQualifies++;
            }
            if (Boolean.TRUE.equals(i.getNotificationCndp())) {
                cndp++;
            }
            if (Boolean.TRUE.equals(i.getSignalementMacertNational())) {
                signalements++;
            }
            if (i.getStatutNotificationM2() != StatutNotificationM2.NON_APPLICABLE) {
                m2++;
            }
            if (i.getStatutNotificationM2() == StatutNotificationM2.ACQUITTE) {
                m2Acquittees++;
            }
        }

        List<Long> ids = liste.stream().map(Incident::getId).toList();
        List<Recommandation> recos = ids.isEmpty() ? List.of() : recommandations.findByIncidentIdIn(ids);
        long aFaire = compter(recos, StatutRecommandation.A_FAIRE);
        long bloquees = compter(recos, StatutRecommandation.BLOQUEE);
        long confirmees = compter(recos, StatutRecommandation.CONFIRMEE);
        long annulees = compter(recos, StatutRecommandation.ANNULEE);
        long enRetard = recos.stream().filter(r -> r.getStatut() == StatutRecommandation.A_FAIRE
                && maintenant.isAfter(r.getEcheance())).count();
        long enquetes = ids.isEmpty() ? 0 : audits.countByIncidentIdIn(ids);

        Indicateurs ind = new Indicateurs(p.du(), p.au(), etablissement == null ? NATIONAL : etablissement, maintenant,
                liste.size(), parGravite.get(Gravite.CRITIQUE), parStatut.get(StatutIncident.FAUSSE_ALERTE),
                parGravite, parType, parStatut, etablissement == null ? parEtablissement : null,
                new Qualification(qualifies, dansDelai, pct(dansDelai, qualifies),
                        qualifies == 0 ? null : Math.round((double) cumulMinutes / qualifies), horsDelaiNonQualifies),
                new SuiviRecommandations(recos.size(), aFaire, enRetard, bloquees, confirmees, annulees,
                        pct(confirmees, recos.size() - annulees)),
                new Obligations(cndp, signalements, m2, m2Acquittees, enquetes));
        return new Calcul(ind, liste);
    }

    /** Période [du, au], bornes incluses ; par défaut les 30 derniers jours ; 366 jours au plus. */
    static Periode periode(Instant du, Instant au, Instant maintenant) {
        Instant fin = au != null ? au : maintenant;
        Instant debut = du != null ? du : fin.minus(PERIODE_PAR_DEFAUT);
        if (!debut.isBefore(fin)) {
            throw ApiException.validation("du", "Doit précéder « au ».");
        }
        if (Duration.between(debut, fin).compareTo(PERIODE_MAX) > 0) {
            throw ApiException.validation("au", "Période de 366 jours au plus.");
        }
        return new Periode(debut, fin);
    }

    static Double pct(long partie, long total) {
        return total <= 0 ? null : Math.round(1000.0 * partie / total) / 10.0;
    }

    private static long compter(List<Recommandation> recos, StatutRecommandation statut) {
        return recos.stream().filter(r -> r.getStatut() == statut).count();
    }
}
