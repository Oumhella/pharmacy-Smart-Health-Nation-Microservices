LOCK TABLE pharmacist_assignment IN SHARE MODE;

DO $$
BEGIN
    IF EXISTS (
        SELECT pharmacist_uid FROM pharmacist_assignment
        WHERE ended_at IS NULL
        GROUP BY pharmacist_uid HAVING COUNT(*) > 1
    ) THEN
        RAISE EXCEPTION 'Plusieurs affectations actives existent pour un pharmacien. Conserver une seule affectation active par pharmacien avant de relancer Flyway.';
    END IF;
END;
$$;

CREATE UNIQUE INDEX pharmacist_assignment_active_uid
    ON pharmacist_assignment (pharmacist_uid)
    WHERE ended_at IS NULL;

DROP INDEX pharmacist_assignment_active_pair;
