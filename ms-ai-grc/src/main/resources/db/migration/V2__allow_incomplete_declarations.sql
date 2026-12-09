-- Incomplete declarations must be persisted so the researcher can finish them later.
ALTER TABLE ai_system ALTER COLUMN name DROP NOT NULL;
ALTER TABLE ai_system ALTER COLUMN organization DROP NOT NULL;
ALTER TABLE ai_system ALTER COLUMN intended_use DROP NOT NULL;
