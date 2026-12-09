-- ms-recherche : périmètre structuré des projets et historique des extractions.

-- Périmètre structuré (JSON PerimetreRecherche) : saisi au dépôt (Personne 1), validé par le comité,
-- appliqué tel quel à l'entrepôt OMOP. Le champ texte "perimetre" reste : justification lisible.
-- Projets existants : '{}' = périmètre non renseigné (statistiques et extraction refusées).
ALTER TABLE projet
    ADD COLUMN perimetre_structure JSONB NOT NULL DEFAULT '{}'::jsonb;

-- Historique des extractions : qui a extrait quoi, quand, avec quel périmètre.
CREATE TABLE extraction (
    id                  BIGSERIAL PRIMARY KEY,
    projet_id           BIGINT        NOT NULL REFERENCES projet (id),
    chercheur_id        VARCHAR(100)  NOT NULL,    -- "sub" du JWT INS
    domaine             VARCHAR(20)   NOT NULL,    -- PERSON / VISIT / CONDITION / MEASUREMENT / DRUG
    nb_lignes           INTEGER       NOT NULL,
    tronquee            BOOLEAN       NOT NULL,    -- vrai si la limite de lignes a été atteinte
    perimetre           JSONB         NOT NULL,    -- copie du périmètre appliqué
    date_extraction     TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_extraction_projet ON extraction (projet_id);
