-- V1: initial schema for S2 (spec section 6, Appendix A)

CREATE TABLE registry_entry (
                                id                      uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                                ai_id                   varchar(64)  NOT NULL UNIQUE,
                                ai_version              varchar(64),
                                ai_name                 varchar(200) NOT NULL,
                                organization            varchar(200) NOT NULL,
                                public_sector           boolean      NOT NULL DEFAULT false,
                                certification_required  boolean      NOT NULL DEFAULT false,
                                risk_class              varchar(10)  NOT NULL CHECK (risk_class IN ('LOW','MEDIUM','HIGH')),
                                status                  varchar(12)  NOT NULL CHECK (status IN ('CERTIFIED','SUSPENDED')),
                                certified_at            date,
                                next_recertification_at date,
                                suspended_at            timestamptz,
                                suspension_reason       varchar(40),
                                last_decision_id        uuid,
                                updated_at              timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE certification_dossier (
                                       id                       uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                                       type                     varchar(16)  NOT NULL CHECK (type IN ('INITIAL','RECERTIFICATION')),
                                       ai_id                    varchar(64)  NOT NULL,
                                       ai_version               varchar(64),
                                       owner_uid                varchar(64)  NOT NULL,
                                       status                   varchar(24)  NOT NULL CHECK (status IN ('DRAFT','SUBMITTED','UNDER_REVIEW',
                                                                                                        'COMPLEMENT_REQUESTED','IN_EVALUATION','EVALUATED','CERTIFIED',
                                                                                                        'REJECTED','WITHDRAWN','EXPIRED')),
                                       risk_class_snapshot      varchar(10)  NOT NULL CHECK (risk_class_snapshot IN ('LOW','MEDIUM','HIGH')),
                                       ai_name_snapshot         varchar(200) NOT NULL,
                                       organization_snapshot    varchar(200) NOT NULL,
                                       public_sector            boolean      NOT NULL DEFAULT false,
                                       certification_required   boolean      NOT NULL DEFAULT false,
                                       s1_read_at               timestamptz  NOT NULL,
                                       previous_dossier_id      uuid REFERENCES certification_dossier(id),
                                       recert_entry_id          uuid REFERENCES registry_entry(id),
                                       recert_due_date          date,
                                       prediction_endpoint_url  text,
                                       prediction_endpoint_meta jsonb,
                                       assigned_evaluator_uid   varchar(64),
                                       complement_round         int          NOT NULL DEFAULT 0,
                                       opened_at                timestamptz  NOT NULL DEFAULT now(),
                                       submitted_at             timestamptz,
                                       closed_at                timestamptz,
                                       updated_at               timestamptz  NOT NULL DEFAULT now(),
                                       version                  bigint       NOT NULL DEFAULT 0,
                                       CONSTRAINT uq_recert UNIQUE (recert_entry_id, recert_due_date)
);
-- one active dossier per AI
CREATE UNIQUE INDEX uq_active_dossier_per_ai ON certification_dossier (ai_id)
    WHERE status NOT IN ('CERTIFIED','REJECTED','WITHDRAWN','EXPIRED');
CREATE INDEX idx_dossier_owner  ON certification_dossier (owner_uid);
CREATE INDEX idx_dossier_status ON certification_dossier (status);

CREATE TABLE dossier_document (
                                  id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                                  dossier_id      uuid NOT NULL REFERENCES certification_dossier(id),
                                  doc_type        varchar(24)  NOT NULL CHECK (doc_type IN ('TECHNICAL_DOC','INTERNAL_TEST_RESULTS','SECURITY_AUDIT','OTHER')),
                                  file_name       varchar(255) NOT NULL,
                                  content_type    varchar(100) NOT NULL,
                                  size_bytes      bigint       NOT NULL,
                                  sha256          varchar(64)  NOT NULL,
                                  storage_key     varchar(500) NOT NULL,
                                  uploaded_by_uid varchar(64)  NOT NULL,
                                  uploaded_at     timestamptz  NOT NULL DEFAULT now(),
                                  deleted_at      timestamptz
);
CREATE INDEX idx_document_dossier ON dossier_document (dossier_id);

CREATE TABLE complement_request (
                                    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                                    dossier_id       uuid NOT NULL REFERENCES certification_dossier(id),
                                    requested_by_uid varchar(64) NOT NULL,
                                    message          text        NOT NULL,
                                    round            int         NOT NULL,
                                    requested_at     timestamptz NOT NULL DEFAULT now(),
                                    due_at           timestamptz NOT NULL,
                                    answered_at      timestamptz
);
CREATE INDEX idx_complement_due ON complement_request (due_at) WHERE answered_at IS NULL;

CREATE TABLE test_set (
                          id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                          name                varchar(200) NOT NULL,
                          description         text,
                          task_type           varchar(40)  NOT NULL,
                          record_count        int          NOT NULL,
                          subgroup_attributes jsonb,
                          storage_key         varchar(500) NOT NULL,
                          sha256              varchar(64)  NOT NULL,
                          created_by_uid      varchar(64)  NOT NULL,
                          created_at          timestamptz  NOT NULL DEFAULT now(),
                          retired_at          timestamptz
);

CREATE TABLE evaluation (
                            id             uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                            dossier_id     uuid NOT NULL REFERENCES certification_dossier(id),
                            test_set_id    uuid NOT NULL REFERENCES test_set(id),
                            mode           varchar(10) NOT NULL CHECK (mode IN ('MANUAL','AUTOMATED')),
                            status         varchar(10) NOT NULL CHECK (status IN ('PLANNED','RUNNING','COMPLETED','FAILED','FINALIZED')),
                            started_by_uid varchar(64) NOT NULL,
                            started_at     timestamptz NOT NULL DEFAULT now(),
                            completed_at   timestamptz,
                            finalized_at   timestamptz,
                            metrics        jsonb,
                            bias           jsonb,
                            robustness     jsonb,
                            report         jsonb,
                            notes          text,
                            error_message  text
);
CREATE INDEX idx_evaluation_dossier ON evaluation (dossier_id);

CREATE TABLE decision (
                          id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                          ai_id             varchar(64) NOT NULL,
                          dossier_id        uuid REFERENCES certification_dossier(id),
                          registry_entry_id uuid REFERENCES registry_entry(id),
                          kind              varchar(20) NOT NULL CHECK (kind IN ('CERTIFICATION','SUSPENSION_REVIEW')),
                          outcome           varchar(12) NOT NULL CHECK (outcome IN ('CERTIFIED','REJECTED','SUSPENDED','MAINTAINED')),
                          justification     text        NOT NULL,
                          decided_by_uid    varchar(64) NOT NULL,
                          decided_at        timestamptz NOT NULL DEFAULT now(),
                          version_no        int         NOT NULL,
                          CONSTRAINT uq_decision_version UNIQUE (ai_id, version_no),
                          CONSTRAINT ck_decision_target CHECK (
                              (kind = 'CERTIFICATION' AND dossier_id IS NOT NULL) OR
                              (kind = 'SUSPENSION_REVIEW' AND registry_entry_id IS NOT NULL))
);

-- circular reference: registry_entry <-> decision
ALTER TABLE registry_entry
    ADD CONSTRAINT fk_registry_last_decision FOREIGN KEY (last_decision_id) REFERENCES decision(id);

CREATE TABLE suspension_case (
                                 id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
                                 registry_entry_id uuid NOT NULL REFERENCES registry_entry(id),
                                 incident_id       varchar(64) NOT NULL UNIQUE,
                                 severity          varchar(20) NOT NULL,
                                 summary           text,
                                 occurred_at       timestamptz,
                                 received_at       timestamptz NOT NULL DEFAULT now(),
                                 received_from_uid varchar(64) NOT NULL,
                                 status            varchar(12) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN','CONFIRMED','MAINTAINED')),
                                 resolved_by_uid   varchar(64),
                                 resolved_at       timestamptz,
                                 decision_id       uuid REFERENCES decision(id)
);
CREATE INDEX idx_suspension_status ON suspension_case (status);

CREATE TABLE audit_event (
                             id             bigserial PRIMARY KEY,
                             occurred_at    timestamptz NOT NULL DEFAULT now(),
                             actor_uid      varchar(64),
                             actor_roles    text,
                             action         varchar(60) NOT NULL,
                             entity_type    varchar(40) NOT NULL,
                             entity_id      varchar(64),
                             details        jsonb,
                             correlation_id varchar(64),
                             prev_hash      varchar(64),
                             hash           varchar(64)
);
CREATE INDEX idx_audit_entity ON audit_event (entity_type, entity_id);

-- Append-only enforcement (spec 10.5, 10.6), see notes in the chat
CREATE FUNCTION forbid_modification() RETURNS trigger AS $$
BEGIN
  RAISE EXCEPTION '% on % is not allowed: table is append-only', TG_OP, TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_event_append_only
    BEFORE UPDATE OR DELETE ON audit_event
  FOR EACH ROW EXECUTE FUNCTION forbid_modification();
CREATE TRIGGER trg_audit_event_no_truncate
    BEFORE TRUNCATE ON audit_event
  FOR EACH STATEMENT EXECUTE FUNCTION forbid_modification();

CREATE TRIGGER trg_decision_append_only
    BEFORE UPDATE OR DELETE ON decision
  FOR EACH ROW EXECUTE FUNCTION forbid_modification();
CREATE TRIGGER trg_decision_no_truncate
    BEFORE TRUNCATE ON decision
  FOR EACH STATEMENT EXECUTE FUNCTION forbid_modification();
