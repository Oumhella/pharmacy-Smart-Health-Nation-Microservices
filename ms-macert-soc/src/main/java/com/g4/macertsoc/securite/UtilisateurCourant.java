package com.g4.macertsoc.securite;

import java.util.List;
import java.util.Set;

/**
 * Appelant authentifié, lu uniquement dans le jeton G1 (§5, §8.1). Les en-têtes {@code X-Actor-*}
 * ou {@code X-User-*} ne sont jamais acceptés comme preuve d'identité.
 * <p>
 * Dans un contrôleur, il suffit de le déclarer en paramètre : {@code lister(UtilisateurCourant u, ...)}.
 *
 * @param sub                claim {@code sub} : e-mail du compte, ou nom du service pour un jeton système
 * @param uid                claim {@code uid} : identifiant du compte G1 ({@code null} pour un jeton système)
 * @param roles              rôles G1 reconnus
 * @param etablissements     établissements autorisés (RSSI)
 * @param etablissementActif établissement choisi chez G1 ; c'est lui qui borne ce que voit un RSSI
 * @param servicesReferent   services dont le compte est référent (vide sinon)
 * @param service            {@code true} pour un jeton {@code client_credentials}
 */
public record UtilisateurCourant(
        String sub,
        String uid,
        Set<RolePlateforme> roles,
        List<String> etablissements,
        String etablissementActif,
        List<ServiceReferent> servicesReferent,
        boolean service) {

    public UtilisateurCourant {
        roles = Set.copyOf(roles);
        etablissements = List.copyOf(etablissements);
        servicesReferent = List.copyOf(servicesReferent);
    }

    public boolean estAnalyste() {
        return roles.contains(RolePlateforme.ANALYSTE_CERT);
    }

    public boolean estDeclarant() {
        return roles.contains(RolePlateforme.DECLARANT_HOPITAL);
    }

    public boolean estAdministrateur() {
        return roles.contains(RolePlateforme.SUPER_ADMIN);
    }

    public boolean estReferent() {
        return !servicesReferent.isEmpty();
    }

    public boolean estReferentDe(String serviceDestinataire) {
        return servicesReferent.stream().anyMatch(s -> s.service().equals(serviceDestinataire));
    }

    /** Nom à inscrire dans l'historique : uid pour une personne, nom du service pour un système. */
    public String auteur() {
        return service ? sub : uid;
    }
}
