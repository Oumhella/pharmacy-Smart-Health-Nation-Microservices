-- =====================================================================
-- V2 : référentiel initial des 7 sources autorisées sur la porte commune
-- (§11.4, D3, D4). Administrable ensuite via /admin/sources (T28).
-- =====================================================================

INSERT INTO source (service, groupe, active, types_autorises, derniere_alerte, modifie_le, version)
VALUES
    ('ms-identite-ins', 'G1', TRUE,
     'ECHECS_CONNEXION,CONNEXIONS_MASSIVES,COMPTE_BLOQUE,JETON_SUSPECT',
     NULL, CURRENT_TIMESTAMP, 0),
    ('ms-ia-fraude', 'G1', TRUE,
     'COMPTE_COMPROMIS,USURPATION',
     NULL, CURRENT_TIMESTAMP, 0),
    ('ms-citizen-multilingual', 'G2', TRUE,
     'FAUSSE_ALERTE_PUBLIQUE,HAMECONNAGE,ABUS_PORTAIL',
     NULL, CURRENT_TIMESTAMP, 0),
    ('ms-pharmacy-sentinel', 'G2', TRUE,
     'ACCES_ANORMAL,COMPTE_PARTAGE,DONNEES_FALSIFIEES',
     NULL, CURRENT_TIMESTAMP, 0),
    ('ms-entrepot-omop', 'G3', TRUE,
     'EXPORT_ANORMAL,ACCES_NON_AUTORISE',
     NULL, CURRENT_TIMESTAMP, 0),
    ('ms-health-data-exchange', 'G5', TRUE,
     'PARTENAIRE_INCONNU,ECHANGE_REFUSE',
     NULL, CURRENT_TIMESTAMP, 0),
    ('ms-mdp-clinique', 'G4', TRUE,
     'ACCES_ANORMAL,ACCES_HORS_ETABLISSEMENT',
     NULL, CURRENT_TIMESTAMP, 0);

