package com.g4.macertsoc.integration;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Lecture seule des comptes de G1 (D23, §10.1) : S3 ne modifie ni ne copie jamais un compte ;
 * il ne garde que l'{@code uid}.
 * <ul>
 *     <li>{@link #lireCompte} : vérifier un analyste assigné ou un référent avant de l'enregistrer ;</li>
 *     <li>{@link #listerAnalystes} : alimenter la fenêtre « Assigner » (cache court, jamais en base).</li>
 * </ul>
 * Si G1 ne répond pas : {@code ApiException(IDENTITE_INDISPONIBLE)} (502), rien n'est enregistré.
 */
public interface ClientComptesG1 {

    /** Compte par {@code uid}, quel que soit son rôle ; vide si G1 ne le connaît pas (404). */
    Optional<CompteG1> lireCompte(String uid);

    /** Compte par {@code uid}, cherché parmi les comptes de ce rôle G1 seulement ; vide s'il n'en fait pas partie. */
    Optional<CompteG1> lireCompte(String uid, String role);

    /** Comptes {@code ANALYSTE_CERT} actifs. */
    List<CompteG1> listerAnalystes();

    /**
     * Vue minimale d'un compte G1.
     *
     * @param uid        identifiant stable du compte
     * @param statut     {@code ACTIF} ou {@code INACTIF}
     * @param roles      rôles G1 du compte
     * @param nomAffiche « Prénom Nom » quand G1 le fournit (liste des analystes), sinon {@code null}
     */
    record CompteG1(String uid, String statut, Set<String> roles, String nomAffiche) {

        public boolean estActif() {
            return "ACTIF".equals(statut);
        }

        public boolean aLeRole(String role) {
            return roles != null && roles.contains(role);
        }
    }
}
