package com.g4.macertsoc.stats;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.g4.macertsoc.config.OptionsMetier;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.StatutNotificationM2;
import com.g4.macertsoc.incident.StatutRecommandation;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.indicateurs.RapportPdf;
import com.g4.macertsoc.persistance.depot.EvenementSecuriteDepot;
import com.g4.macertsoc.persistance.depot.IncidentDepot;
import com.g4.macertsoc.persistance.depot.OutboxM2Depot;
import com.g4.macertsoc.persistance.depot.RecommandationDepot;
import com.g4.macertsoc.persistance.depot.SourceAutoriseeDepot;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.persistance.entite.SourceAutorisee;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * T41 · {@code GET /stats} pour la supervision du Health Data Hub (§9.9, D22) : 12 éléments du catalogue
 * {@code supervision/g4-ms-macert-soc-supervision-catalogue.md}, comptages agrégés uniquement (ni nom, ni numéro
 * d'incident, ni établissement). Réponse mise en cache 5 min ; un élément qui ne peut pas être calculé est omis.
 */
@Service
public class ServiceStats {

    public static final String SOURCE = "macert";
    private static final Duration TRENTE_JOURS = Duration.ofDays(30);
    private static final Logger log = LoggerFactory.getLogger(ServiceStats.class);

    private final IncidentDepot incidents;
    private final EvenementSecuriteDepot evenements;
    private final RecommandationDepot recommandations;
    private final OutboxM2Depot outbox;
    private final SourceAutoriseeDepot sources;
    private final Clock horloge;
    private final Duration dureeCache;

    private volatile Reponse enCache;
    private volatile Instant expireLe = Instant.MIN;

    public ServiceStats(IncidentDepot incidents, EvenementSecuriteDepot evenements,
                        RecommandationDepot recommandations, OutboxM2Depot outbox, SourceAutoriseeDepot sources,
                        Clock horloge, OptionsMetier options) {
        this.incidents = incidents;
        this.evenements = evenements;
        this.recommandations = recommandations;
        this.outbox = outbox;
        this.sources = sources;
        this.horloge = horloge;
        this.dureeCache = options.cacheStats();
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Element(String code, String libelle, String affichage, Map<String, Object> donnees) {
    }

    public record Reponse(String source, Instant genereLe, List<Element> elements) {
    }

    /** Réponse en cache tant qu'elle a moins de 5 min (§9.9 : réponse en moins de 5 s). */
    public Reponse lire() {
        Instant maintenant = horloge.instant();
        Reponse r = enCache;
        if (r != null && maintenant.isBefore(expireLe)) {
            return r;
        }
        synchronized (this) {
            if (enCache != null && horloge.instant().isBefore(expireLe)) {
                return enCache;
            }
            Reponse calculee = calculer();
            enCache = calculee;
            expireLe = calculee.genereLe().plus(dureeCache);
            return calculee;
        }
    }

    /** Vide le cache (tests, exploitation). */
    public void invalider() {
        enCache = null;
        expireLe = Instant.MIN;
    }

    @Transactional(readOnly = true)
    public Reponse calculer() {
        Instant maintenant = horloge.instant();
        Instant il30j = maintenant.minus(TRENTE_JOURS);
        YearMonth moisCourant = YearMonth.from(maintenant.atZone(ZoneOffset.UTC));
        Instant debut6Mois = moisCourant.minusMonths(6).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        List<Element> elements = new ArrayList<>();
        ajouter(elements, "incidents_ouverts", () -> {
            long ouverts = 0;
            for (StatutIncident s : StatutIncident.values()) {
                if (!s.estTermine()) {
                    ouverts += incidents.countByStatut(s);
                }
            }
            return element("incidents_ouverts", "Incidents en cours", "kpi", kpi(ouverts, "nombre"));
        });
        ajouter(elements, "incidents_ouverts_par_statut", () -> {
            List<List<Object>> lignes = new ArrayList<>();
            for (StatutIncident s : StatutIncident.values()) {
                if (!s.estTermine()) {
                    lignes.add(List.<Object>of(RapportPdf.libelle(s), incidents.countByStatut(s)));
                }
            }
            return element("incidents_ouverts_par_statut", "Incidents en cours par étape", "tableau",
                    tableau(List.of("Statut", "Nombre"), lignes));
        });

        List<Incident> declares6Mois = incidents.findByDateDeclarationGreaterThanEqual(debut6Mois);
        List<Incident> declares30j = declares6Mois.stream().filter(i -> !i.getDateDeclaration().isBefore(il30j)).toList();

        ajouter(elements, "incidents_declares_30j_par_gravite", () -> {
            List<String> categories = new ArrayList<>();
            List<Long> valeurs = new ArrayList<>();
            for (Gravite g : Gravite.values()) {
                categories.add(RapportPdf.libelle(g));
                valeurs.add(declares30j.stream().filter(i -> i.getGravite() == g).count());
            }
            return element("incidents_declares_30j_par_gravite", "Incidents déclarés sur 30 jours, par gravité",
                    "barres", barres(categories, valeurs));
        });
        ajouter(elements, "incidents_declares_30j_par_type", () -> {
            List<String> categories = new ArrayList<>();
            List<Long> valeurs = new ArrayList<>();
            for (TypeIncident t : TypeIncident.values()) {
                categories.add(RapportPdf.libelle(t));
                valeurs.add(declares30j.stream().filter(i -> i.getType() == t).count());
            }
            return element("incidents_declares_30j_par_type", "Incidents déclarés sur 30 jours, par type",
                    "barres", barres(categories, valeurs));
        });
        ajouter(elements, "incidents_declares_par_mois", () -> {
            List<Map<String, Object>> points = new ArrayList<>();
            for (int k = 6; k >= 1; k--) {
                YearMonth mois = moisCourant.minusMonths(k);
                long n = declares6Mois.stream()
                        .filter(i -> YearMonth.from(i.getDateDeclaration().atZone(ZoneOffset.UTC)).equals(mois))
                        .count();
                Map<String, Object> point = new LinkedHashMap<>();
                point.put("date", mois.toString());
                point.put("valeur", n);
                points.add(point);
            }
            return element("incidents_declares_par_mois", "Incidents déclarés par mois", "courbe",
                    Map.of("points", points));
        });

        List<Incident> qualifies30j = incidents.findByDateQualificationGreaterThanEqual(il30j);
        ajouter(elements, "qualification_dans_delai_30j_pct", () -> {
            if (qualifies30j.isEmpty()) {
                return null;
            }
            long dansDelai = qualifies30j.stream()
                    .filter(i -> !i.getDateQualification().isAfter(i.getEcheanceQualification())).count();
            Map<String, Object> d = kpi(pct(dansDelai, qualifies30j.size()), "pourcentage");
            d.put("dans_delai", dansDelai);
            d.put("total", qualifies30j.size());
            return element("qualification_dans_delai_30j_pct", "Qualifications dans le délai (loi 05-20), 30 jours",
                    "kpi", d);
        });
        ajouter(elements, "delai_moyen_qualification_30j_min", () -> {
            if (qualifies30j.isEmpty()) {
                return null;
            }
            double moyenne = qualifies30j.stream()
                    .mapToLong(i -> Duration.between(i.getDateDeclaration(), i.getDateQualification()).toMinutes())
                    .average().orElse(0);
            return element("delai_moyen_qualification_30j_min", "Délai moyen de qualification, 30 jours", "kpi",
                    kpi(Math.round(moyenne), "minutes"));
        });
        ajouter(elements, "qualifications_en_retard", () -> element("qualifications_en_retard",
                "Incidents non qualifiés hors délai", "kpi",
                kpi(incidents.countByStatutAndEcheanceQualificationBefore(StatutIncident.DECLARE, maintenant), "nombre")));
        ajouter(elements, "fausses_alertes_30j_pct", () -> {
            if (declares30j.isEmpty()) {
                return null;
            }
            long fausses = declares30j.stream().filter(i -> i.getStatut() == StatutIncident.FAUSSE_ALERTE).count();
            Map<String, Object> d = kpi(pct(fausses, declares30j.size()), "pourcentage");
            d.put("fausses_alertes", fausses);
            d.put("total", declares30j.size());
            return element("fausses_alertes_30j_pct", "Part de fausses alertes, 30 jours", "kpi", d);
        });
        ajouter(elements, "evenements_recus_24h_par_source", () -> {
            Instant il24h = maintenant.minus(Duration.ofHours(24));
            List<String> categories = new ArrayList<>();
            List<Long> valeurs = new ArrayList<>();
            for (SourceAutorisee s : sources.findAllByOrderByGroupeAscServiceAsc()) {
                categories.add(s.getService());
                valeurs.add(evenements.countBySourceAndRecuLeAfter(s.getService(), il24h));
            }
            return element("evenements_recus_24h_par_source", "Alertes reçues des services sur 24 h", "barres",
                    barres(categories, valeurs));
        });
        ajouter(elements, "recommandations_par_statut", () -> element("recommandations_par_statut",
                "Recommandations envoyées aux services", "tableau", tableau(List.of("Statut", "Nombre"), List.of(
                        List.<Object>of("À faire", recommandations.countByStatut(StatutRecommandation.A_FAIRE)),
                        List.<Object>of("Bloquée", recommandations.countByStatut(StatutRecommandation.BLOQUEE)),
                        List.<Object>of("Confirmée (30 jours)", recommandations.countByStatutAndConfirmeLeAfter(
                                StatutRecommandation.CONFIRMEE, il30j))))));
        ajouter(elements, "recertifications_ia_demandees_30j", () -> element("recertifications_ia_demandees_30j",
                "Re-certifications IA demandées à S2, 30 jours", "kpi",
                kpi(outbox.countByStatutAndAcquitteLeAfter(StatutNotificationM2.ACQUITTE, il30j), "nombre")));

        return new Reponse(SOURCE, maintenant, List.copyOf(elements));
    }

    /* ------------------------------------------------------------------ outils */

    private static void ajouter(List<Element> elements, String code, Supplier<Element> calcul) {
        try {
            Element e = calcul.get();
            if (e != null) {
                elements.add(e);
            }
        } catch (RuntimeException ex) {
            // §9.9 : un élément incalculable est omis, jamais remplacé par une valeur fausse
            log.warn("Élément /stats {} omis : {}", code, ex.getClass().getSimpleName());
        }
    }

    private static Element element(String code, String libelle, String affichage, Map<String, Object> donnees) {
        return new Element(code, libelle, affichage, donnees);
    }

    private static Map<String, Object> kpi(Object valeur, String unite) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("valeur", valeur);
        d.put("unite", unite);
        return d;
    }

    private static Map<String, Object> barres(List<String> categories, List<Long> valeurs) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("categories", categories);
        d.put("valeurs", valeurs);
        return d;
    }

    private static Map<String, Object> tableau(List<String> colonnes, List<List<Object>> lignes) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("colonnes", colonnes);
        d.put("lignes", lignes);
        return d;
    }

    private static double pct(long partie, long total) {
        return Math.round(1000.0 * partie / total) / 10.0;
    }
}
