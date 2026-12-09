-- ============================================================================
-- Seed de démonstration idempotent pour ms-identite-ins (MySQL 8.4 — identity_db)
-- Données 100 % fictives. Sûr à réexécuter (INSERT IGNORE).
-- Ne duplique ni n'écrase DevDataSeeder ; complète avec :
--   - Patient INS-MA-2026-66310982 (TAZI Karim, EF345678)
--   - Patient INS-MA-2026-55901122 (MANSOURI Nadia, GH456789, droits_ouverts = 0)
-- Aucune ligne NOT_FOUND n'est insérée dans dgsn_citizen :
--   DgsnService retourne NOT_FOUND naturellement pour toute CNIE absente (ex. ZZ000000).
-- ============================================================================

-- 1. Référentiel simulateur DGSN (cas VALID et STOLEN ; inconnu => NOT_FOUND)
INSERT IGNORE INTO dgsn_citizen (cnie, status, nom, prenom, date_naissance, sexe) VALUES
    ('AB123456', 'VALID',  'ALAMI',    'Youssef', '1988-04-12', 'M'),
    ('CD789012', 'VALID',  'BENALI',   'Salma',   '1992-09-23', 'F'),
    ('EF345678', 'VALID',  'TAZI',     'Karim',   '1975-01-15', 'M'),
    ('GH456789', 'VALID',  'MANSOURI', 'Nadia',   '1981-03-19', 'F'),
    ('ST999999', 'STOLEN', 'ZIANI',    'Omar',    '1985-06-30', 'M');

-- 2. Patients MPI (golden patients + doublon provisoire + droits fermés)
INSERT IGNORE INTO patient (
    ins, cnie, nom, prenom, date_naissance, sexe,
    statut, merged_into_ins, organisme_amo, droits_ouverts, statut_ald
) VALUES
    ('INS-MA-2026-88492014', 'AB123456', 'ALAMI',    'Youssef', '1988-04-12', 'M', 'QUALIFIEE',   NULL, 'CNSS',  b'1', b'0'),
    ('INS-MA-2026-88492099', 'AB123456', 'ALAMI',    'Youssef', '1988-04-12', 'M', 'PROVISOIRE',  NULL, 'CNSS',  b'1', b'0'),
    ('INS-MA-2026-77120345', 'CD789012', 'BENALI',   'Salma',   '1992-09-23', 'F', 'QUALIFIEE',   NULL, 'CNOPS', b'1', b'1'),
    ('INS-MA-2026-66310982', 'EF345678', 'TAZI',     'Karim',   '1975-01-15', 'M', 'VALIDEE',     NULL, 'CNSS',  b'1', b'0'),
    ('INS-MA-2026-55901122', 'GH456789', 'MANSOURI', 'Nadia',   '1981-03-19', 'F', 'QUALIFIEE',   NULL, 'CNOPS', b'0', b'0');

-- 3. Identifiants locaux hospitaliers (IPP), résolus par INS pour éviter toute dépendance à l'AUTO_INCREMENT
INSERT IGNORE INTO local_identifier (establishment_code, ipp, patient_id)
SELECT 'CHU-RAB-01', 'IPP-104', id FROM patient WHERE ins = 'INS-MA-2026-88492014';

INSERT IGNORE INTO local_identifier (establishment_code, ipp, patient_id)
SELECT 'HOP-RAB-02', 'IPP-872', id FROM patient WHERE ins = 'INS-MA-2026-88492014';

INSERT IGNORE INTO local_identifier (establishment_code, ipp, patient_id)
SELECT 'HOP-RAB-03', 'IPP-309', id FROM patient WHERE ins = 'INS-MA-2026-88492099';

INSERT IGNORE INTO local_identifier (establishment_code, ipp, patient_id)
SELECT 'CHU-FES-01', 'IPP-512', id FROM patient WHERE ins = 'INS-MA-2026-77120345';

INSERT IGNORE INTO local_identifier (establishment_code, ipp, patient_id)
SELECT 'HOP-TNG-01', 'IPP-640', id FROM patient WHERE ins = 'INS-MA-2026-66310982';

-- 4. Consentements Loi 09-08
INSERT IGNORE INTO consent_record (ins, care_allowed, ai_training_allowed, source, updated_by, updated_at) VALUES
    ('INS-MA-2026-88492014', b'1', b'1', 'G1_FALLBACK', 'SEED_SYSTEM', UTC_TIMESTAMP(6)),
    ('INS-MA-2026-77120345', b'1', b'0', 'G1_FALLBACK', 'SEED_SYSTEM', UTC_TIMESTAMP(6)),
    ('INS-MA-2026-66310982', b'1', b'1', 'G1_FALLBACK', 'SEED_SYSTEM', UTC_TIMESTAMP(6)),
    ('INS-MA-2026-55901122', b'1', b'0', 'G1_FALLBACK', 'SEED_SYSTEM', UTC_TIMESTAMP(6));
