-- =============================================================================
-- 004_analytics.sql — migration additive « Analytics Hub » (étape 7, sous-étape 2)
--
-- Fournit le schéma `analytics` et ses VUES AGRÉGÉES, briques du futur endpoint
-- `GET /supervision/hub` (Membre 2). Aucune table n'est créée ni modifiée :
-- uniquement des vues en LECTURE SEULE au-dessus de `admin.*` et `region_*`.
--
-- Idempotent : CREATE SCHEMA IF NOT EXISTS / CREATE OR REPLACE. Rejouable.
--
-- Application :
--   psql "$DATABASE_URL" -f db/migrations/004_analytics.sql
--
-- Note : sur une base NEUVE, ce script n'est pas encore monté dans
-- /docker-entrypoint-initdb.d (dépendance Membre 3 / docker-compose).
--
-- -----------------------------------------------------------------------------
-- Confidentialité (règles imposées)
-- -----------------------------------------------------------------------------
--   * aucune vue n'expose `pseudonyme`, `person_id`, `person_source_value` ni
--     l'INS : toutes rendent des AGRÉGATS ;
--   * les effectifs PATIENTS < seuil (5) sont MASQUÉS (NULL) via
--     analytics.masquer_effectif() ;
--   * `region IS NULL` dénote le niveau NATIONAL, où les patients sont
--     DÉDUPLIQUÉS entre les trois régions (COUNT(DISTINCT person_id) — le
--     `person_id` est déterministe, donc identique d'une région à l'autre) ;
--   * risque de réidentification par SOUSTRACTION : ne jamais publier
--     simultanément un total national ET la ventilation par région pour un
--     même indicateur (règle appliquée dans la couche API).
--
-- Les volumes de MESSAGES (familles 1 et 4) ne sont pas des effectifs patients
-- et ne sont donc pas masqués ; seuls les comptages de PATIENTS le sont.
-- =============================================================================

CREATE SCHEMA IF NOT EXISTS analytics;

COMMENT ON SCHEMA analytics IS
    'Vues agrégées (lecture seule) pour GET /supervision/hub — Membre 2. '
    'Aucune donnée individuelle ; effectifs patients < 5 masqués (NULL).';


-- -----------------------------------------------------------------------------
-- Masquage des petits effectifs (seuil initial : 5)
-- -----------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION analytics.masquer_effectif(effectif bigint)
RETURNS bigint
LANGUAGE sql
IMMUTABLE
AS $$
    SELECT CASE WHEN effectif IS NULL OR effectif < 5 THEN NULL ELSE effectif END;
$$;

COMMENT ON FUNCTION analytics.masquer_effectif(bigint) IS
    'Retourne NULL si l''effectif patient est inférieur au seuil de confidentialité (5), sinon l''effectif.';


-- =============================================================================
-- 1. INGESTION — volumes de messages par jour, statut et source
-- =============================================================================

-- Série temporelle : un message = une ligne de `admin.journal_ingestion`.
CREATE OR REPLACE VIEW analytics.v_ingestion_par_jour AS
SELECT date_trunc('day', recu_le)::date AS jour,
       source,
       statut,
       count(*) AS nb_dossiers
FROM admin.journal_ingestion
GROUP BY 1, 2, 3;

COMMENT ON VIEW analytics.v_ingestion_par_jour IS
    'Volumes de dossiers (messages) par jour, source (kafka|http) et statut. '
    'Volumes de messages : non masqués.';

-- Synthèse par source : statuts + patients consentants distincts.
CREATE OR REPLACE VIEW analytics.v_ingestion_synthese AS
SELECT source,
       count(*)                                        AS recus,
       count(*) FILTER (WHERE statut = 'accepte')      AS acceptes,
       count(*) FILTER (WHERE statut = 'sans_region')  AS sans_region,
       count(*) FILTER (WHERE statut = 'rejete')       AS rejetes,
       count(*) FILTER (WHERE statut = 'erreur')       AS erreurs,
       analytics.masquer_effectif(
           count(DISTINCT pseudonyme) FILTER (
               WHERE statut IN ('accepte', 'sans_region')
                 AND pseudonyme <> 'inconnu'
           )
       )                                               AS patients_distincts
FROM admin.journal_ingestion
GROUP BY source;

COMMENT ON VIEW analytics.v_ingestion_synthese IS
    'Synthèse d''ingestion par source : comptes par statut et patients distincts '
    '(messages ≠ patients ; les rejets « inconnu » sont exclus). patients_distincts masqué < 5.';


-- =============================================================================
-- 2. PRÉVALENCE — dénominateur patients et numérateur par pathologie
-- =============================================================================

-- Dénominateur : patients par région ; `region IS NULL` = national dédupliqué.
CREATE OR REPLACE VIEW analytics.v_patients_par_region AS
WITH personnes AS (
    SELECT 'region_fes'::text    AS region, person_id FROM region_fes.person
    UNION ALL
    SELECT 'region_rabat',       person_id FROM region_rabat.person
    UNION ALL
    SELECT 'region_tanger',      person_id FROM region_tanger.person
)
SELECT region,
       analytics.masquer_effectif(count(DISTINCT person_id)) AS nb_patients
FROM personnes
GROUP BY GROUPING SETS ((region), ());

COMMENT ON VIEW analytics.v_patients_par_region IS
    'Dénominateur de prévalence : patients par région. region IS NULL = national '
    '(patients dédupliqués entre régions via COUNT(DISTINCT person_id)). Masqué < 5.';

-- Numérateur : patients par région et par pathologie (code source conservé).
CREATE OR REPLACE VIEW analytics.v_prevalence_par_pathologie AS
WITH diagnostics AS (
    SELECT 'region_fes'::text AS region, person_id, condition_concept_id, condition_source_value
    FROM region_fes.condition_occurrence
    UNION ALL
    SELECT 'region_rabat', person_id, condition_concept_id, condition_source_value
    FROM region_rabat.condition_occurrence
    UNION ALL
    SELECT 'region_tanger', person_id, condition_concept_id, condition_source_value
    FROM region_tanger.condition_occurrence
)
SELECT region,
       condition_concept_id,
       condition_source_value,
       analytics.masquer_effectif(count(DISTINCT person_id)) AS nb_patients
FROM diagnostics
GROUP BY GROUPING SETS (
    (region, condition_concept_id, condition_source_value),
    (condition_concept_id, condition_source_value)
);

COMMENT ON VIEW analytics.v_prevalence_par_pathologie IS
    'Numérateur de prévalence : patients par (région, pathologie). region IS NULL = national '
    'dédupliqué. condition_source_value (système|code) conserve le code d''origine. Masqué < 5.';


-- =============================================================================
-- 3. HbA1c — statistiques agrégées (LOINC 4548-4, NGSP %, plage 3–20)
-- =============================================================================

CREATE OR REPLACE VIEW analytics.v_hba1c_par_region AS
WITH mesures AS (
    SELECT 'region_fes'::text AS region, person_id, value_as_number AS valeur
    FROM region_fes.measurement
    WHERE measurement_source_value = 'http://loinc.org|4548-4'
      AND unit_source_value = '%'
    UNION ALL
    SELECT 'region_rabat', person_id, value_as_number
    FROM region_rabat.measurement
    WHERE measurement_source_value = 'http://loinc.org|4548-4'
      AND unit_source_value = '%'
    UNION ALL
    SELECT 'region_tanger', person_id, value_as_number
    FROM region_tanger.measurement
    WHERE measurement_source_value = 'http://loinc.org|4548-4'
      AND unit_source_value = '%'
),
-- Statistiques brutes (avant masquage) : nb_patients_reels porte le seuil.
stats AS (
    SELECT region,
           count(DISTINCT person_id) FILTER (WHERE valeur BETWEEN 3 AND 20) AS nb_patients_reels,
           count(*) FILTER (WHERE valeur BETWEEN 3 AND 20)                  AS nb_mesures,
           round(avg(valeur) FILTER (WHERE valeur BETWEEN 3 AND 20), 2)     AS valeur_moyenne,
           round(
               (percentile_cont(0.5) WITHIN GROUP (ORDER BY valeur)
                   FILTER (WHERE valeur BETWEEN 3 AND 20))::numeric, 2
           )                                                                AS valeur_mediane,
           count(*) FILTER (WHERE valeur IS NULL OR valeur NOT BETWEEN 3 AND 20) AS mesures_hors_plage
    FROM mesures
    GROUP BY GROUPING SETS ((region), ())
)
-- Confidentialité : si l'effectif patient distinct < 5, TOUTES les colonnes
-- (nb_mesures, nb_patients, valeur_moyenne, valeur_mediane, mesures_hors_plage)
-- sont NULL. Le seul fait de publier une statistique (moyenne, médiane, …)
-- sur un groupe de moins de 5 patients permettrait de réidentifier des valeurs
-- individuelles. À partir de 5 patients inclus, les statistiques sont conservées.
SELECT region,
       CASE WHEN nb_patients_reels >= 5 THEN nb_mesures         END AS nb_mesures,
       analytics.masquer_effectif(nb_patients_reels)               AS nb_patients,
       CASE WHEN nb_patients_reels >= 5 THEN valeur_moyenne     END AS valeur_moyenne,
       CASE WHEN nb_patients_reels >= 5 THEN valeur_mediane     END AS valeur_mediane,
       CASE WHEN nb_patients_reels >= 5 THEN mesures_hors_plage END AS mesures_hors_plage
FROM stats;

COMMENT ON VIEW analytics.v_hba1c_par_region IS
    'HbA1c (LOINC 4548-4, NGSP %, plage 3–20) : nb de mesures et de patients, moyenne, '
    'médiane et mesures hors plage, par région. region IS NULL = national. IFCC exclu. '
    'Toutes les colonnes sont masquées (NULL) tant que l''effectif patient distinct < 5.';


-- =============================================================================
-- 4. ANOMALIES — synthèse par date, source, type de ressource et motif
-- =============================================================================

CREATE OR REPLACE VIEW analytics.v_anomalies_resume AS
SELECT date_trunc('day', a.cree_le)::date AS jour,
       j.source,
       a.type_ressource,
       a.motif,
       count(*) AS nb
FROM admin.anomalies a
LEFT JOIN admin.journal_ingestion j ON j.id = a.journal_id
GROUP BY 1, 2, 3, 4;

COMMENT ON VIEW analytics.v_anomalies_resume IS
    'Anomalies de routage agrégées par jour, source, type de ressource et motif. '
    'N''expose ni id de ressource FHIR ni établissement. Volumes non masqués.';
