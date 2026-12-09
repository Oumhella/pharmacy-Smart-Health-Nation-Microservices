-- =============================================================================
-- Ajouts au profil chercheur :
--   - lien_publications  : URL vers profil de publications (optionnel)
--   - justificatif_*     : stockage du fichier justificatif de diplôme
-- =============================================================================

ALTER TABLE recherche.chercheur
    ADD COLUMN IF NOT EXISTS lien_publications    VARCHAR(500),
    ADD COLUMN IF NOT EXISTS justificatif_nom     VARCHAR(255),
    ADD COLUMN IF NOT EXISTS justificatif_chemin  VARCHAR(500);

COMMENT ON COLUMN recherche.chercheur.lien_publications IS
    'URL vers profil de publications (Google Scholar, ResearchGate, etc.).';
COMMENT ON COLUMN recherche.chercheur.justificatif_nom IS
    'Nom original du fichier justificatif de diplôme uploadé par le chercheur.';
COMMENT ON COLUMN recherche.chercheur.justificatif_chemin IS
    'Chemin de stockage local du fichier (relatif au répertoire UPLOAD_DIR).';
