package com.g4.macertsoc.incident;

/** Statut d'un incident (§18.2). Les transitions sont contrôlées par {@link MachineEtatsIncident}. */
public enum StatutIncident {
    DECLARE,
    QUALIFIE,
    EN_TRAITEMENT,
    EN_ATTENTE_CONFIRMATION,
    CLOS,
    FAUSSE_ALERTE;

    /** Un incident clos ou classé fausse alerte n'accepte plus aucune action. */
    public boolean estTermine() {
        return this == CLOS || this == FAUSSE_ALERTE;
    }
}
