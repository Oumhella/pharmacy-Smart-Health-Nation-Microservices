-- =====================================================================
-- V4 : la source d'alertes de G3 prend le nom du client que G1 a déjà
-- créé pour l'entrepôt (`entrepot-omop`, scope stats.read). S3 exige
-- source = sub du jeton : G3 envoie ainsi ses alertes avec son client
-- actuel, sans renommage chez G1 ni chez G3.
-- =====================================================================

UPDATE source
SET service = 'entrepot-omop',
    modifie_le = CURRENT_TIMESTAMP
WHERE service = 'ms-entrepot-omop';
