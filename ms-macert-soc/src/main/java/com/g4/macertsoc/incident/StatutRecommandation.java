package com.g4.macertsoc.incident;

/** Statut d'une recommandation (§18.7). « En retard » n'est pas un statut : c'est A_FAIRE après l'échéance. */
public enum StatutRecommandation {
    A_FAIRE,
    CONFIRMEE,
    BLOQUEE,
    ANNULEE;

    /** Une recommandation ouverte empêche la clôture de l'incident (§9.6). */
    public boolean estOuverte() {
        return this == A_FAIRE || this == BLOQUEE;
    }
}
