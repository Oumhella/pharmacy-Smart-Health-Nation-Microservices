package com.g4.macertsoc.historique;

import com.g4.macertsoc.persistance.entite.HistoriqueIncident;

import java.time.Instant;

/**
 * Entrée d'historique exposée par l'API sur le détail d'un incident ({@code GET /incidents/{numero}}, §9.8, T8).
 *
 * @param date        date UTC de l'action
 * @param auteur      identifiant {@code uid} de la personne, nom du service ou {@code S3}
 * @param libelle     description concise de l'action (sans donnée de santé)
 * @param automatique {@code true} si l'entrée résulte d'un traitement automatique ou système
 * @param interne     {@code true} pour les entrées réservées au CERT (M4, alertes techniques)
 */
public record EntreeHistorique(
        Instant date,
        String auteur,
        String libelle,
        boolean automatique,
        boolean interne) {

    public static EntreeHistorique de(HistoriqueIncident entite) {
        return new EntreeHistorique(
                entite.getDateAction(),
                entite.getAuteur(),
                entite.getLibelle(),
                entite.isAutomatique(),
                entite.isInterne());
    }
}

