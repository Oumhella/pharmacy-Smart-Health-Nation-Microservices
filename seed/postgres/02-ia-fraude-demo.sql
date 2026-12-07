-- ============================================================================
-- Seed de démonstration idempotent pour ms-ia-fraude (PostgreSQL 16 — db_ia_fraude)
-- Respecte le schéma ms-ia-fraude/schema_historique.sql et les formats attendus
-- par decisions.py (/api/v1/fraud/cases) et supervision.py (/api/v1/fraude/stats).
-- Données 100 % fictives. Sûr à réexécuter (ON CONFLICT DO NOTHING).
-- ============================================================================

-- 1. Dossiers de revue fraude liés aux golden patients et FSE de démonstration
INSERT INTO dossier_fraude (
    id, fse_id, statut, evaluation, montant, cree_le, decide_le, decide_par, justification
) VALUES
    (
        '11111111-1111-4111-8111-111111111101',
        'FSE-DEMO-VAL-001',
        'PENDING_REVIEW',
        '{"statut_controle":"ALERTE","motif":"Montant facturé supérieur à la base TNR PHARM-300 (250.00 vs 150.00 MAD).","controles":{"frequence":true,"tarif_tnr":false,"aiTrainingAllowed":true},"scoring":{"risk_score":0.62,"risk_level":"MEDIUM"},"dpi_statut":"VALIDEE","encounter_id":"DISP-DEMO-VAL-001","demonstration":false,"ins":"INS-MA-2026-88492014","inpe_praticien":"INPE-PH-00881","montant_total_facture":"250.00","base_tnr":"150.00"}',
        '105.00',
        '2026-11-20T09:15:00+00:00',
        NULL,
        NULL,
        NULL
    ),
    (
        '11111111-1111-4111-8111-111111111102',
        'FSE-DEMO-CONS-VAL-001',
        'PENDING_REVIEW',
        '{"statut_controle":"ALERTE","motif":"Vérification manuelle AGENT_AMO requise sur consultation spécialiste.","controles":{"frequence":true,"aiTrainingAllowed":true},"scoring":{"risk_score":0.78,"risk_level":"HIGH"},"dpi_statut":"VALIDEE","encounter_id":"ENC-DEMO-001","demonstration":false,"ins":"INS-MA-2026-88492014","inpe_praticien":"INPE000000003","montant_total_facture":"150.00","base_tnr":"150.00"}',
        '105.00',
        '2026-11-24T11:30:00+00:00',
        NULL,
        NULL,
        NULL
    ),
    (
        '11111111-1111-4111-8111-111111111103',
        'FSE-DEMO-PAID-005',
        'AUTO_APPROVED',
        '{"statut_controle":"OK","motif":"Contrôles conformes, score de risque faible.","controles":{"frequence":true,"aiTrainingAllowed":true},"scoring":{"risk_score":0.12,"risk_level":"LOW"},"dpi_statut":"VALIDEE","encounter_id":"DISP-DEMO-PAID-005","demonstration":false,"ins":"INS-MA-2026-66310982","inpe_praticien":"INPE-PH-00774","montant_total_facture":"120.00","base_tnr":"120.00"}',
        '84.00',
        '2026-11-18T14:00:00+00:00',
        NULL,
        NULL,
        NULL
    ),
    (
        '11111111-1111-4111-8111-111111111104',
        'FSE-DEMO-CONS-PAID-002',
        'APPROVED',
        '{"statut_controle":"OK","motif":"Bilan biologique conforme au protocole ALD.","controles":{"frequence":true,"aiTrainingAllowed":false},"scoring":{"risk_score":0.15,"risk_level":"LOW"},"dpi_statut":"VALIDEE","encounter_id":"ENC-DEMO-002","demonstration":false,"ins":"INS-MA-2026-77120345","inpe_praticien":"INPE000000003","montant_total_facture":"120.00","base_tnr":"120.00"}',
        '120.00',
        '2026-11-25T09:45:00+00:00',
        '2026-11-26T10:15:00+00:00',
        'agent-amo-seed',
        'Acte BIO-120 conforme au protocole ALD'
    )
ON CONFLICT DO NOTHING;

-- 2. Soumissions Kafka historiques pour /api/v1/fraude/stats (supervision.py)
INSERT INTO soumission (session, fse_id, empreinte, resultat) VALUES
    (
        'kafka.fse.validee.pharmacie.reel',
        'FSE-DEMO-VAL-001',
        repeat('a', 64),
        '{"statut":"ALERTE","motif":"Montant facturé supérieur à la base TNR.","controles":{"frequence":true,"aiTrainingAllowed":true},"scoring":{"risk_score":0.62,"risk_level":"MEDIUM"}}'
    ),
    (
        'kafka.fse.validee.pharmacie.reel',
        'FSE-DEMO-PAID-005',
        repeat('b', 64),
        '{"statut":"OK","motif":null,"controles":{"frequence":true,"aiTrainingAllowed":true},"scoring":{"risk_score":0.12,"risk_level":"LOW"}}'
    ),
    (
        'kafka.fse.validee.reel',
        'FSE-DEMO-CONS-VAL-001',
        repeat('c', 64),
        '{"statut":"ALERTE","motif":"Vérification manuelle requise.","controles":{"frequence":true,"aiTrainingAllowed":true},"scoring":{"risk_score":0.78,"risk_level":"HIGH"}}'
    ),
    (
        'kafka.fse.validee.reel',
        'FSE-DEMO-CONS-PAID-002',
        repeat('d', 64),
        '{"statut":"OK","motif":null,"controles":{"frequence":true,"aiTrainingAllowed":false},"scoring":{"risk_score":0.15,"risk_level":"LOW"}}'
    )
ON CONFLICT DO NOTHING;

-- 3. Historique de fréquence d'actes (cohérent avec le calcul de fenêtre glissante)
INSERT INTO acte_frequence (session, ins, praticien, acte, date_soin, consultation, fse_id) VALUES
    ('kafka.fse.validee.pharmacie.reel', 'INS-MA-2026-88492014', 'INPE-PH-00881', 'PHARM-300', '2026-11-20', 'DISP-DEMO-VAL-001', 'FSE-DEMO-VAL-001'),
    ('kafka.fse.validee.pharmacie.reel', 'INS-MA-2026-66310982', 'INPE-PH-00774', 'BIO-120',   '2026-11-18', 'DISP-DEMO-PAID-005', 'FSE-DEMO-PAID-005'),
    ('kafka.fse.validee.reel',           'INS-MA-2026-88492014', 'INPE000000003', 'CS-150',    '2026-11-24', 'CONS-DEMO-VAL-001', 'FSE-DEMO-CONS-VAL-001'),
    ('kafka.fse.validee.reel',           'INS-MA-2026-77120345', 'INPE000000003', 'BIO-120',   '2026-11-25', 'CONS-DEMO-PAID-002', 'FSE-DEMO-CONS-PAID-002')
ON CONFLICT DO NOTHING;
