-- =============================================================================
-- 002_cible_dpi.sql — migration additive « cible DPI » (étapes 1-2)
--
-- Idempotent : rejouable sur une base neuve comme sur une base déjà peuplée.
-- Aucune suppression, aucun renommage, aucun changement de type de colonne.
-- Les valeurs par défaut BIGSERIAL des clés existantes sont laissées intactes ;
-- les nouvelles tables acceptent des ids explicites (BIGINT, sans séquence).
--
-- Le bloc encadré par les marqueurs CIBLE_DPI (voir ci-dessous) est IDENTIQUE
-- à celui de db/omop_schema.sql (test de parité : tests/test_cible_dpi.py).
--
-- Application :
--   * base NEUVE      -> via omop_schema.sql (montage docker /docker-entrypoint-initdb.d/)
--   * base EXISTANTE  -> psql "$DATABASE_URL" -f db/migrations/002_cible_dpi.sql
-- =============================================================================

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
