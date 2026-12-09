package com.g4.macertsoc.incident;

/**
 * Types d'événements de sécurité reçus sur la porte commune (§11.4, §18.4).
 * Chaque valeur connaît le {@link TypeIncident} créé lorsque l'alerte n'est pas regroupée.
 */
public enum TypeEvenement {
    ECHECS_CONNEXION(TypeIncident.COMPTE_COMPROMIS),
    CONNEXIONS_MASSIVES(TypeIncident.COMPTE_COMPROMIS),
    COMPTE_BLOQUE(TypeIncident.COMPTE_COMPROMIS),
    JETON_SUSPECT(TypeIncident.COMPTE_COMPROMIS),
    COMPTE_COMPROMIS(TypeIncident.COMPTE_COMPROMIS),
    USURPATION(TypeIncident.COMPTE_COMPROMIS),
    COMPTE_PARTAGE(TypeIncident.COMPTE_COMPROMIS),
    ACCES_ANORMAL(TypeIncident.FUITE_DONNEES),
    ACCES_HORS_ETABLISSEMENT(TypeIncident.FUITE_DONNEES),
    ACCES_NON_AUTORISE(TypeIncident.FUITE_DONNEES),
    EXPORT_ANORMAL(TypeIncident.FUITE_DONNEES),
    FAUSSE_ALERTE_PUBLIQUE(TypeIncident.FAUSSE_ALERTE_PUBLIQUE),
    HAMECONNAGE(TypeIncident.HAMECONNAGE),
    ABUS_PORTAIL(TypeIncident.INDISPONIBILITE),
    PARTENAIRE_INCONNU(TypeIncident.CYBERATTAQUE),
    ECHANGE_REFUSE(TypeIncident.CYBERATTAQUE),
    DONNEES_FALSIFIEES(TypeIncident.CYBERATTAQUE);

    private final TypeIncident typeIncidentParDefaut;

    TypeEvenement(TypeIncident typeIncidentParDefaut) {
        this.typeIncidentParDefaut = typeIncidentParDefaut;
    }

    /** Correspondance §18.4 : type d'incident créé à partir d'une alerte isolée. */
    public TypeIncident typeIncidentParDefaut() {
        return typeIncidentParDefaut;
    }
}

