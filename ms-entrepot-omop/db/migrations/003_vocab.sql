-- =============================================================================
-- 003_vocab.sql — migration additive « vocab » (étape 3)
--
-- Idempotent : rejouable sur base neuve comme sur base déjà peuplée.
-- Vocabulaires Athena (OHDSI). Aucune FK entre tables vocab ; aucun GRANT.
-- Le bloc encadré par les marqueurs VOCAB (voir ci-dessous) est IDENTIQUE à
-- celui de db/omop_schema.sql (test de parité : tests/test_vocab.py).
--
-- Application :
--   * base NEUVE      -> via omop_schema.sql (montage docker /docker-entrypoint-initdb.d/)
--   * base EXISTANTE  -> psql "$DATABASE_URL" -f db/migrations/003_vocab.sql
-- =============================================================================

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
