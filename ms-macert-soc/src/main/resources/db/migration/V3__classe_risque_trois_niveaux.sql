-- Classe de risque d'une IA alignée sur S1 et S2 (contrat v2.4, §10.2 et §10.4) : trois niveaux.
-- S2 n'accepte dans M2 que FAIBLE, MOYEN ou ELEVE ; S1 publie LOW, MEDIUM ou HIGH.
ALTER TABLE outbox_m2 DROP CONSTRAINT ck_outbox_m2_classe_risque;

UPDATE outbox_m2
SET classe_risque = CASE classe_risque
                        WHEN 'MINIMAL' THEN 'FAIBLE'
                        WHEN 'LIMITE' THEN 'MOYEN'
                        WHEN 'INACCEPTABLE' THEN 'ELEVE'
                        ELSE classe_risque
                    END
WHERE classe_risque IS NOT NULL;

ALTER TABLE outbox_m2 ADD CONSTRAINT ck_outbox_m2_classe_risque CHECK (
    classe_risque IS NULL OR classe_risque IN ('FAIBLE', 'MOYEN', 'ELEVE')
);
