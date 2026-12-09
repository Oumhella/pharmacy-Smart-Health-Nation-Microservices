-- =====================================================================
-- V5 : seules les sources de G1 et de G4 envoient des alertes
-- automatiques. Les services de G2, G3 et G5 restent concernés par S3
-- (déclarations des RSSI, recommandations à leur référent, statistiques
-- pour G3), mais n'envoient pas d'alertes : leurs sources sont
-- désactivées, sans être supprimées. Le super admin peut en réactiver
-- une depuis l'administration (PUT /admin/sources/{service}).
-- =====================================================================

UPDATE source
SET active = FALSE,
    modifie_le = CURRENT_TIMESTAMP
WHERE groupe IN ('G2', 'G3', 'G5');
