package com.g4.macertsoc.historique;

import com.g4.macertsoc.persistance.depot.HistoriqueIncidentDepot;
import com.g4.macertsoc.persistance.entite.HistoriqueIncident;
import com.g4.macertsoc.persistance.entite.Incident;
import com.g4.macertsoc.securite.Cloisonnement;
import com.g4.macertsoc.securite.UtilisateurCourant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

/**
 * Service transversal de traçabilité des incidents (§9.8, §16, T8).
 * <ul>
 *     <li>Enregistre en ajout seul « qui, quand, quoi » dans {@code historique} ;</li>
 *     <li>Masque automatiquement les entrées {@code interne = true} (M4, alertes techniques) au RSSI ;</li>
 *     <li>Vérifie le cloisonnement avant toute lecture pour un utilisateur.</li>
 * </ul>
 */
@Service
public class ServiceHistorique {

    public static final String AUTEUR_SYSTEME_S3 = "S3";
    private static final int LONGUEUR_MAX_LIBELLE = 500;

    private final HistoriqueIncidentDepot depot;
    private final Cloisonnement cloisonnement;
    private final Clock horloge;

    public ServiceHistorique(HistoriqueIncidentDepot depot, Cloisonnement cloisonnement, Clock horloge) {
        this.depot = depot;
        this.cloisonnement = cloisonnement;
        this.horloge = horloge;
    }

    /** Action réalisée par un utilisateur (visible par le RSSI de l'établissement et par le CERT). */
    @Transactional
    public EntreeHistorique enregistrerAction(Incident incident, UtilisateurCourant acteur, String libelle) {
        return enregistrer(incident, auteurDe(acteur), libelle, false, false);
    }

    /** Action humaine réservée au CERT (ex. lancement d'une enquête M4, rattachement/détachement d'alerte). */
    @Transactional
    public EntreeHistorique enregistrerActionInterne(Incident incident, UtilisateurCourant acteur, String libelle) {
        return enregistrer(incident, auteurDe(acteur), libelle, false, true);
    }

    /** Action automatique visible (ex. démarrage du délai de qualification, décision S2 reçue). */
    @Transactional
    public EntreeHistorique enregistrerAutomatique(Incident incident, String auteurSysteme, String libelle) {
        return enregistrer(incident, auteurSysteme, libelle, true, false);
    }

    /** Événement automatique technique réservé au CERT (ex. alerte reçue sur la porte commune, regroupement). */
    @Transactional
    public EntreeHistorique enregistrerAutomatiqueInterne(Incident incident, String auteurSysteme, String libelle) {
        return enregistrer(incident, auteurSysteme, libelle, true, true);
    }

    /** Point d'entrée générique pour inscrire une entrée non modifiable dans l'historique d'un incident. */
    @Transactional
    public EntreeHistorique enregistrer(
            Incident incident,
            String auteur,
            String libelle,
            boolean automatique,
            boolean interne) {
        Objects.requireNonNull(incident, "L'incident est obligatoire pour journaliser l'historique.");
        if (!StringUtils.hasText(auteur)) {
            throw new IllegalArgumentException("L'auteur de l'entrée d'historique est obligatoire.");
        }
        if (!StringUtils.hasText(libelle)) {
            throw new IllegalArgumentException("Le libellé de l'entrée d'historique est obligatoire.");
        }

        String auteurNormalise = tronquer(auteur.trim(), 120);
        String libelleNormalise = tronquer(libelle.trim(), LONGUEUR_MAX_LIBELLE);

        HistoriqueIncident sauvegarde = depot.save(new HistoriqueIncident(
                incident,
                horloge.instant(),
                auteurNormalise,
                libelleNormalise,
                automatique,
                interne));
        return EntreeHistorique.de(sauvegarde);
    }

    /**
     * Retourne l'historique d'un incident après contrôle du cloisonnement (§9.8, §16) :
     * un RSSI hors établissement reçoit {@code 404 INCIDENT_INCONNU} ; un RSSI autorisé ne voit pas
     * les entrées internes (M4, alertes techniques).
     */
    @Transactional(readOnly = true)
    public List<EntreeHistorique> listerPour(Incident incident, UtilisateurCourant utilisateur) {
        Objects.requireNonNull(incident, "L'incident est obligatoire.");
        Objects.requireNonNull(utilisateur, "L'utilisateur courant est obligatoire.");
        cloisonnement.verifierAccesIncident(utilisateur, incident.getNumero(), incident.getEtablissementId());
        return lister(incident.getId(), utilisateur.estAnalyste());
    }

    /** Liste les entrées chronologiques d'un incident en filtrant ou non les entrées internes. */
    @Transactional(readOnly = true)
    public List<EntreeHistorique> lister(Long incidentId, boolean inclureInternes) {
        List<HistoriqueIncident> entrees = inclureInternes
                ? depot.findByIncidentIdOrderByDateActionAsc(incidentId)
                : depot.findByIncidentIdAndInterneFalseOrderByDateActionAsc(incidentId);
        return entrees.stream().map(EntreeHistorique::de).toList();
    }

    private static String auteurDe(UtilisateurCourant acteur) {
        Objects.requireNonNull(acteur, "L'acteur courant est obligatoire.");
        String auteur = acteur.auteur();
        if (StringUtils.hasText(auteur)) {
            return auteur;
        }
        if (StringUtils.hasText(acteur.sub())) {
            return acteur.sub();
        }
        throw new IllegalArgumentException("Impossible de déterminer l'auteur dans le jeton.");
    }

    private static String tronquer(String valeur, int max) {
        if (valeur.length() <= max) {
            return valeur;
        }
        return valeur.substring(0, max - 3) + "...";
    }
}

