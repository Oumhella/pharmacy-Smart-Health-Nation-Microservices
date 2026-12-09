package com.g4.macertsoc.incident;

/** Actions de l'analyste soumises à la machine d'états (§9.7). */
public enum ActionIncident {
    /** POST /incidents/{numero}/assignation */
    ASSIGNER,
    /** POST /incidents/{numero}/qualification */
    QUALIFIER,
    /** POST /incidents/{numero}/fausse-alerte */
    CLASSER_FAUSSE_ALERTE,
    /** POST /incidents/{numero}/audits (première action possible : QUALIFIE → EN_TRAITEMENT) */
    ENQUETER,
    /** POST /incidents/{numero}/recommandations */
    RECOMMANDER,
    /** POST /incidents/{numero}/cloture */
    CLOTURER
}
