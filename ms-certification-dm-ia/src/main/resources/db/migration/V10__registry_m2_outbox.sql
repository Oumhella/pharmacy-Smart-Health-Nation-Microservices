-- V10 (Person 2): what the S3 contract v2.3 needs on top of the spec schema (V1).
--   * readable numbers: CERT-IA-YYYY-NNN (certificate, shown in the public registry and quoted by S3)
--                       DOS-CERT-YYYY-NNN (reference_s2, returned to S3 when M2 is accepted)
--   * M2 idempotency on (caller service, Idempotency-Key) and a hash of the received payload
--   * s3_decision_outbox: decisions sent back to S3 (POST /api/v1/macert/incidents/{n}/decisions-s2)

CREATE SEQUENCE certificate_number_seq START 1;
CREATE SEQUENCE suspension_reference_seq START 1;

-- registry_entry is empty before this migration (nothing wrote to it in V1), so NOT NULL is safe.
ALTER TABLE registry_entry ADD COLUMN certificate_number varchar(20) NOT NULL;
ALTER TABLE registry_entry ADD CONSTRAINT uq_registry_certificate_number UNIQUE (certificate_number);
CREATE INDEX idx_registry_status ON registry_entry (status);
CREATE INDEX idx_registry_due ON registry_entry (next_recertification_at) WHERE status = 'CERTIFIED';

-- suspension_case (V1) keeps its columns; the M2 fields of the S3 contract are mapped as:
--   gravite -> severity, resume -> summary, date_qualification -> occurred_at, caller sub -> received_from_uid
ALTER TABLE suspension_case ADD COLUMN reference_s2      varchar(20)  NOT NULL;
ALTER TABLE suspension_case ADD COLUMN idempotency_key   varchar(100) NOT NULL;
ALTER TABLE suspension_case ADD COLUMN payload_hash      varchar(64)  NOT NULL;
ALTER TABLE suspension_case ADD COLUMN ai_id             varchar(64)  NOT NULL;
ALTER TABLE suspension_case ADD COLUMN certificate_id    varchar(20);
ALTER TABLE suspension_case ADD COLUMN risk_class_s3     varchar(10);
ALTER TABLE suspension_case ADD COLUMN establishment_id  varchar(64);
ALTER TABLE suspension_case ADD COLUMN already_suspended boolean NOT NULL DEFAULT false;
ALTER TABLE suspension_case ADD CONSTRAINT uq_suspension_reference UNIQUE (reference_s2);
ALTER TABLE suspension_case ADD CONSTRAINT uq_suspension_idempotency UNIQUE (received_from_uid, idempotency_key);
ALTER TABLE suspension_case ADD CONSTRAINT ck_suspension_severity CHECK (severity IN ('GRAVE','CRITIQUE'));
CREATE INDEX idx_suspension_entry ON suspension_case (registry_entry_id);

CREATE TABLE s3_decision_outbox (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    suspension_case_id uuid         NOT NULL REFERENCES suspension_case(id),
    incident_id        varchar(64)  NOT NULL,
    decision           varchar(12)  NOT NULL CHECK (decision IN ('EN_EXAMEN','MAINTENU','SUSPENDU','RETIRE')),
    payload            jsonb        NOT NULL,
    idempotency_key    varchar(100) NOT NULL UNIQUE,
    status             varchar(12)  NOT NULL DEFAULT 'EN_ATTENTE' CHECK (status IN ('EN_ATTENTE','ACQUITTE','ECHEC')),
    attempts           int          NOT NULL DEFAULT 0,
    next_attempt_at    timestamptz  NOT NULL DEFAULT now(),
    last_error         varchar(500),
    created_at         timestamptz  NOT NULL DEFAULT now(),
    updated_at         timestamptz  NOT NULL DEFAULT now(),
    acknowledged_at    timestamptz
);
CREATE INDEX idx_outbox_due ON s3_decision_outbox (next_attempt_at) WHERE status = 'EN_ATTENTE';
CREATE INDEX idx_outbox_case ON s3_decision_outbox (suspension_case_id);

CREATE INDEX idx_evaluation_status ON evaluation (status);
CREATE INDEX idx_decision_dossier ON decision (dossier_id);
