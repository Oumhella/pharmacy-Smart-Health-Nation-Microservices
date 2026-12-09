-- =============================================================================
-- Schéma OMOP CDM minimal pour le Health Data Hub G3
-- 3 schémas régionaux × 5 tables chacun
-- Idempotent : CREATE SCHEMA / TABLE IF NOT EXISTS
-- =============================================================================

DO $$
DECLARE
    region TEXT;
    regions TEXT[] := ARRAY['region_fes', 'region_rabat', 'region_tanger'];
BEGIN
    FOREACH region IN ARRAY regions LOOP

        EXECUTE format('CREATE SCHEMA IF NOT EXISTS %I', region);

        -- -----------------------------------------------------------------
        -- person
        -- Aucune colonne nominative : pas de nom, pas de date de naissance,
        -- pas d'adresse.  person_source_value = pseudonyme (P-XXXXXXXX).
        -- -----------------------------------------------------------------
        EXECUTE format('
            CREATE TABLE IF NOT EXISTS %I.person (
                person_id               BIGSERIAL    PRIMARY KEY,
                person_source_value     TEXT         NOT NULL UNIQUE,  -- pseudonyme
                gender_concept_id       INTEGER      NOT NULL,          -- 8507 | 8532
                tranche_age             TEXT         NOT NULL,          -- "0-4" … "85+"
                race_concept_id         INTEGER      NOT NULL DEFAULT 0,
                ethnicity_concept_id    INTEGER      NOT NULL DEFAULT 0
            )', region);

        -- -----------------------------------------------------------------
        -- visit_occurrence
        -- -----------------------------------------------------------------
        EXECUTE format('
            CREATE TABLE IF NOT EXISTS %I.visit_occurrence (
                visit_occurrence_id         BIGSERIAL   PRIMARY KEY,
                person_id                   BIGINT      NOT NULL REFERENCES %I.person(person_id),
                visit_concept_id            INTEGER     NOT NULL DEFAULT 0,
                visit_start_datetime        TIMESTAMPTZ,
                visit_end_datetime          TIMESTAMPTZ,
                visit_type_concept_id       INTEGER     NOT NULL DEFAULT 32817,
                visit_source_value          TEXT,         -- fullUrl urn:uuid:…
                care_site_source_value      TEXT          -- établissement_id
            )', region, region);

        -- -----------------------------------------------------------------
        -- condition_occurrence
        -- -----------------------------------------------------------------
        EXECUTE format('
            CREATE TABLE IF NOT EXISTS %I.condition_occurrence (
                condition_occurrence_id     BIGSERIAL   PRIMARY KEY,
                person_id                   BIGINT      NOT NULL REFERENCES %I.person(person_id),
                visit_occurrence_id         BIGINT      REFERENCES %I.visit_occurrence(visit_occurrence_id),
                condition_concept_id        INTEGER     NOT NULL DEFAULT 0,
                condition_start_datetime    TIMESTAMPTZ,
                condition_end_datetime      TIMESTAMPTZ,
                condition_type_concept_id   INTEGER     NOT NULL DEFAULT 32020,
                condition_source_value      TEXT,         -- système|code
                condition_source_concept_id INTEGER     NOT NULL DEFAULT 0
            )', region, region, region);

        -- -----------------------------------------------------------------
        -- measurement
        -- -----------------------------------------------------------------
        EXECUTE format('
            CREATE TABLE IF NOT EXISTS %I.measurement (
                measurement_id              BIGSERIAL   PRIMARY KEY,
                person_id                   BIGINT      NOT NULL REFERENCES %I.person(person_id),
                visit_occurrence_id         BIGINT      REFERENCES %I.visit_occurrence(visit_occurrence_id),
                measurement_concept_id      INTEGER     NOT NULL DEFAULT 0,
                measurement_datetime        TIMESTAMPTZ,
                measurement_type_concept_id INTEGER     NOT NULL DEFAULT 32817,
                value_as_number             NUMERIC,
                unit_concept_id             INTEGER     NOT NULL DEFAULT 0,
                unit_source_value           TEXT,
                measurement_source_value    TEXT,         -- système|code
                value_source_value          TEXT
            )', region, region, region);

        -- -----------------------------------------------------------------
        -- drug_exposure
        -- -----------------------------------------------------------------
        EXECUTE format('
            CREATE TABLE IF NOT EXISTS %I.drug_exposure (
                drug_exposure_id            BIGSERIAL   PRIMARY KEY,
                person_id                   BIGINT      NOT NULL REFERENCES %I.person(person_id),
                visit_occurrence_id         BIGINT      REFERENCES %I.visit_occurrence(visit_occurrence_id),
                drug_concept_id             INTEGER     NOT NULL DEFAULT 0,
                drug_exposure_start_datetime TIMESTAMPTZ,
                drug_exposure_end_datetime  TIMESTAMPTZ,
                drug_type_concept_id        INTEGER     NOT NULL DEFAULT 32817,
                drug_source_value           TEXT,         -- système|code
                drug_source_concept_id      INTEGER     NOT NULL DEFAULT 0,
                quantity                    NUMERIC
            )', region, region, region);

    END LOOP;
END $$;

-- BEGIN CIBLE_DPI
-- Bloc additif « cible DPI » (étapes 1-2). Idempotent.
-- Contenu IDENTIQUE dans db/omop_schema.sql et db/migrations/002_cible_dpi.sql.

CREATE SCHEMA IF NOT EXISTS admin;

-- Journal d'ingestion : jamais l'INS, jamais le contenu du message.
CREATE TABLE IF NOT EXISTS admin.journal_ingestion (
    id                  BIGSERIAL   PRIMARY KEY,
    recu_le             TIMESTAMPTZ NOT NULL DEFAULT now(),
    source              TEXT        NOT NULL CHECK (source IN ('kafka', 'http')),
    pseudonyme          TEXT        NOT NULL,
    regions             TEXT[]      NOT NULL DEFAULT '{}'::text[],
    lignes_par_table    JSONB       NOT NULL DEFAULT '{}'::jsonb,
    ressources_ecartees JSONB       NOT NULL DEFAULT '{}'::jsonb,
    statut              TEXT        NOT NULL,
    duree_ms            INTEGER,
    erreur              TEXT
);

-- Anomalies de routage / ressource : le message n'est jamais rejeté.
CREATE TABLE IF NOT EXISTS admin.anomalies (
    id                BIGSERIAL   PRIMARY KEY,
    journal_id        BIGINT      REFERENCES admin.journal_ingestion(id),
    type_ressource    TEXT,
    id_ressource_fhir TEXT,
    etablissement_id  TEXT,
    motif             TEXT,
    cree_le           TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS ix_anomalies_journal_id ON admin.anomalies (journal_id);

DO $cible_dpi$
DECLARE
    region  TEXT;
    regions TEXT[] := ARRAY['region_fes', 'region_rabat', 'region_tanger'];
BEGIN
    FOREACH region IN ARRAY regions LOOP

        EXECUTE format('CREATE SCHEMA IF NOT EXISTS %I', region);

        -- person : année de naissance (tranche_age conservée, non touchée)
        EXECUTE format('ALTER TABLE %I.person ADD COLUMN IF NOT EXISTS year_of_birth INTEGER', region);
        -- drug_exposure : durée de traitement (drug_type_concept_id et quantity existent déjà)
        EXECUTE format('ALTER TABLE %I.drug_exposure ADD COLUMN IF NOT EXISTS days_supply NUMERIC', region);

        -- care_site : nouvelle table (PK sans séquence) ; nom d'établissement nullable
        EXECUTE format('
            CREATE TABLE IF NOT EXISTS %I.care_site (
                care_site_id                BIGINT      PRIMARY KEY,
                care_site_name              TEXT,
                place_of_service_concept_id INTEGER     NOT NULL DEFAULT 0,
                care_site_source_value      TEXT,
                care_site_source_id         TEXT
            )', region);

        -- procedure_occurrence : nouvelle table ; visit_occurrence_id et dates nullables
        EXECUTE format('
            CREATE TABLE IF NOT EXISTS %I.procedure_occurrence (
                procedure_occurrence_id     BIGINT      PRIMARY KEY,
                person_id                   BIGINT      NOT NULL REFERENCES %I.person(person_id),
                visit_occurrence_id         BIGINT      REFERENCES %I.visit_occurrence(visit_occurrence_id),
                procedure_concept_id        INTEGER     NOT NULL DEFAULT 0,
                procedure_datetime          TIMESTAMPTZ,
                procedure_end_datetime      TIMESTAMPTZ,
                procedure_type_concept_id   INTEGER     NOT NULL DEFAULT 32817,
                procedure_source_value      TEXT,
                procedure_source_concept_id INTEGER     NOT NULL DEFAULT 0,
                procedure_source_id         TEXT
            )', region, region, region);

        -- Index person_id + dates (utiles aussi à ms-recherche) et suppression par patient
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_person_person_id ON %I.person (person_id)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_visit_person_id ON %I.visit_occurrence (person_id)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_visit_start_dt ON %I.visit_occurrence (visit_start_datetime)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_visit_end_dt ON %I.visit_occurrence (visit_end_datetime)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_condition_person_id ON %I.condition_occurrence (person_id)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_condition_start_dt ON %I.condition_occurrence (condition_start_datetime)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_measurement_person_id ON %I.measurement (person_id)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_measurement_dt ON %I.measurement (measurement_datetime)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_drug_person_id ON %I.drug_exposure (person_id)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_drug_start_dt ON %I.drug_exposure (drug_exposure_start_datetime)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_care_site_source_id ON %I.care_site (care_site_source_id)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_procedure_person_id ON %I.procedure_occurrence (person_id)', region);
        EXECUTE format('CREATE INDEX IF NOT EXISTS ix_procedure_dt ON %I.procedure_occurrence (procedure_datetime)', region);

    END LOOP;
END $cible_dpi$;
-- END CIBLE_DPI

-- BEGIN VOCAB
-- Bloc additif « vocab » (étape 3). Idempotent.
-- Contenu IDENTIQUE dans db/omop_schema.sql et db/migrations/003_vocab.sql.

CREATE SCHEMA IF NOT EXISTS vocab;

CREATE TABLE IF NOT EXISTS vocab.concept (
    concept_id       INTEGER NOT NULL PRIMARY KEY,
    concept_name     TEXT,
    domain_id        TEXT,
    vocabulary_id    TEXT,
    concept_class_id TEXT,
    standard_concept TEXT,
    concept_code     TEXT,
    valid_start_date DATE,
    valid_end_date   DATE,
    invalid_reason   TEXT
);

CREATE TABLE IF NOT EXISTS vocab.concept_relationship (
    concept_id_1     INTEGER,
    concept_id_2     INTEGER,
    relationship_id  TEXT,
    valid_start_date DATE,
    valid_end_date   DATE,
    invalid_reason   TEXT
);

CREATE TABLE IF NOT EXISTS vocab.concept_ancestor (
    ancestor_concept_id      INTEGER NOT NULL,
    descendant_concept_id    INTEGER NOT NULL,
    min_levels_of_separation INTEGER,
    max_levels_of_separation INTEGER,
    PRIMARY KEY (ancestor_concept_id, descendant_concept_id)
);

CREATE TABLE IF NOT EXISTS vocab.vocabulary (
    vocabulary_id         TEXT NOT NULL PRIMARY KEY,
    vocabulary_name       TEXT,
    vocabulary_reference  TEXT,
    vocabulary_version    TEXT,
    vocabulary_concept_id INTEGER
);

CREATE TABLE IF NOT EXISTS vocab.domain (
    domain_id         TEXT NOT NULL PRIMARY KEY,
    domain_name       TEXT,
    domain_concept_id INTEGER
);

CREATE TABLE IF NOT EXISTS vocab.source_to_concept_map (
    source_code             TEXT,
    source_concept_id       INTEGER,
    source_vocabulary_id    TEXT,
    source_code_description TEXT,
    target_concept_id       INTEGER,
    target_vocabulary_id    TEXT,
    valid_start_date        DATE,
    valid_end_date          DATE,
    invalid_reason          TEXT
);

CREATE INDEX IF NOT EXISTS ix_vocab_concept_vocab_code ON vocab.concept (vocabulary_id, concept_code);
CREATE INDEX IF NOT EXISTS ix_vocab_concept_id ON vocab.concept (concept_id);
CREATE INDEX IF NOT EXISTS ix_vocab_rel_c1_rel ON vocab.concept_relationship (concept_id_1, relationship_id);
-- END VOCAB
