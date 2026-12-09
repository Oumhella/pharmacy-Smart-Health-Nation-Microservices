package com.g4.macertsoc.securite;

import com.g4.macertsoc.erreur.ApiException;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Cloisonnement des données (§16) : à appeler par chaque service métier après avoir chargé la ressource.
 * <ul>
 *     <li>un analyste CERT voit tout ;</li>
 *     <li>un RSSI ne voit que les incidents de son établissement actif ;</li>
 *     <li>un référent ne voit que les recommandations de son service.</li>
 * </ul>
 * Une ressource hors périmètre renvoie 404 (et non 403) pour ne pas révéler son existence (§15).
 */
@Component
public class Cloisonnement {

    /**
     * Filtre à appliquer aux listes d'incidents ({@code GET /incidents}) :
     * vide pour un analyste (tout), l'établissement actif pour un RSSI.
     */
    public Optional<String> etablissementImpose(UtilisateurCourant u) {
        if (u.estAnalyste()) {
            return Optional.empty();
        }
        if (u.estDeclarant()) {
            return Optional.of(etablissementActifObligatoire(u));
        }
        throw ApiException.interdit("Votre rôle ne donne pas accès aux incidents.");
    }

    /** Lecture ou action sur un incident ({@code GET /incidents/{numero}}, messages, pièces jointes). */
    public void verifierAccesIncident(UtilisateurCourant u, String numero, String etablissementIncident) {
        if (u.estAnalyste()) {
            return;
        }
        if (u.estDeclarant() && etablissementIncident != null
                && etablissementIncident.equals(etablissementActifObligatoire(u))) {
            return;
        }
        throw ApiException.incidentInconnu(numero);
    }

    /**
     * Lecture ou confirmation d'une recommandation (§12.2).
     *
     * @param serviceDestinataire       service visé si le destinataire est un GROUPE, sinon {@code null}
     * @param etablissementDestinataire établissement visé si le destinataire est un ETABLISSEMENT, sinon {@code null}
     */
    public void verifierAccesRecommandation(UtilisateurCourant u, String id, String serviceDestinataire,
                                            String etablissementDestinataire) {
        if (u.estAnalyste()) {
            return;
        }
        if (serviceDestinataire != null && u.estReferentDe(serviceDestinataire)) {
            return;
        }
        if (etablissementDestinataire != null && u.estDeclarant()
                && etablissementDestinataire.equals(u.etablissementActif())) {
            return;
        }
        throw ApiException.recommandationInconnue(id);
    }

    /** Un RSSI sans établissement actif dans son jeton ne peut rien voir : il doit en choisir un chez G1. */
    public String etablissementActifObligatoire(UtilisateurCourant u) {
        String actif = u.etablissementActif();
        if (actif == null || actif.isBlank()) {
            throw ApiException.interdit(
                    "Aucun établissement actif dans le jeton : choisissez votre établissement à la connexion (G1).");
        }
        // Règle G1 : l'établissement actif doit figurer dans la claim etablissements (jamais de liste vide acceptée)
        if (!u.etablissements().contains(actif)) {
            throw ApiException.interdit("L'établissement actif ne fait pas partie de vos établissements autorisés.");
        }
        return actif;
    }
}
