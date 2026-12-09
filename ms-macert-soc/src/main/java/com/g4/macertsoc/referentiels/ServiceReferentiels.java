package com.g4.macertsoc.referentiels;

import com.g4.macertsoc.incident.ClasseRisqueIa;
import com.g4.macertsoc.incident.DecisionS2;
import com.g4.macertsoc.incident.DestinataireType;
import com.g4.macertsoc.incident.Gravite;
import com.g4.macertsoc.incident.GroupePlateforme;
import com.g4.macertsoc.incident.StatutIncident;
import com.g4.macertsoc.incident.StatutNotificationM2;
import com.g4.macertsoc.incident.StatutRecommandation;
import com.g4.macertsoc.incident.TypeEvenement;
import com.g4.macertsoc.incident.TypeIncident;
import com.g4.macertsoc.persistance.depot.SourceAutoriseeDepot;
import com.g4.macertsoc.persistance.entite.SourceAutorisee;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** §10.6 et §18 : listes de valeurs pour les fronts et les autres groupes ({@code GET /referentiels}). */
@Service
public class ServiceReferentiels {

    static final List<String> NATURES_CIBLE = List.of("COMPTE", "IP", "FSE", "ALERTE_PUBLIQUE", "SCHEMA", "ECHANGE",
            "PARTENAIRE", "PORTAIL", "OFFICINE");

    private final SourceAutoriseeDepot sources;

    public ServiceReferentiels(SourceAutoriseeDepot sources) {
        this.sources = sources;
    }

    public record Referentiels(
            List<Gravite> gravites,
            List<TypeIncident> typesIncident,
            List<StatutIncident> statutsIncident,
            Map<String, List<String>> sources,
            Map<TypeEvenement, TypeIncident> typeEvenementVersIncident,
            List<String> naturesCible,
            List<StatutNotificationM2> statutsNotificationM2,
            List<DecisionS2> decisionsS2,
            List<StatutRecommandation> statutsRecommandation,
            List<DestinataireType> destinataires,
            List<GroupePlateforme> groupes,
            List<ClasseRisqueIa> classesRisqueIa) {
    }

    @Transactional(readOnly = true)
    public Referentiels lire() {
        Map<String, List<String>> parSource = new LinkedHashMap<>();
        for (SourceAutorisee s : sources.findAllByOrderByGroupeAscServiceAsc()) {
            if (s.isActive()) {
                parSource.put(s.getService(), s.typesAutorises().stream().map(Enum::name).sorted().toList());
            }
        }
        Map<TypeEvenement, TypeIncident> correspondance = new LinkedHashMap<>();
        Arrays.stream(TypeEvenement.values()).forEach(t -> correspondance.put(t, t.typeIncidentParDefaut()));
        return new Referentiels(List.of(Gravite.values()), List.of(TypeIncident.values()),
                List.of(StatutIncident.values()), parSource, correspondance, NATURES_CIBLE,
                List.of(StatutNotificationM2.values()), List.of(DecisionS2.values()),
                List.of(StatutRecommandation.values()), List.of(DestinataireType.values()),
                List.of(GroupePlateforme.values()), List.of(ClasseRisqueIa.values()));
    }
}
