CREATE TABLE ai_system (
    id UUID PRIMARY KEY,
    owner_uid VARCHAR(128) NOT NULL,
    name VARCHAR(200) NOT NULL,
    version_label VARCHAR(200),
    organization VARCHAR(200) NOT NULL,
    public_sector BOOLEAN NOT NULL DEFAULT FALSE,
    intended_use TEXT NOT NULL,
    training_data_source TEXT,
    status VARCHAR(32) NOT NULL,
    declared_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    submitted_at TIMESTAMPTZ,
    incomplete_since TIMESTAMPTZ,
    incomplete_deadline TIMESTAMPTZ,
    registered_at TIMESTAMPTZ,
    rejection_reason TEXT,
    assigned_agent_uid VARCHAR(128),
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_ai_system_status CHECK (status IN (
        'SUBMITTED', 'INCOMPLETE', 'ABANDONED', 'PRE_CLASSIFIED', 'ASSIGNED',
        'CLASSIFIED', 'IMPACT_ANALYSIS', 'REQUIREMENTS_REVIEW', 'REJECTED', 'REGISTERED'
    ))
);
CREATE INDEX ix_ai_system_owner_uid ON ai_system(owner_uid);
CREATE INDEX ix_ai_system_status_declared_at ON ai_system(status, declared_at);
CREATE INDEX ix_ai_system_assigned_agent_uid ON ai_system(assigned_agent_uid);

CREATE TABLE risk_questionnaire (
    ai_system_id UUID PRIMARY KEY REFERENCES ai_system(id),
    influences_clinical_decision BOOLEAN,
    human_oversight BOOLEAN,
    patient_impact VARCHAR(16),
    CONSTRAINT ck_risk_questionnaire_patient_impact CHECK (
        patient_impact IS NULL OR patient_impact IN ('NONE', 'LOW', 'SERIOUS')
    )
);

CREATE TABLE risk_classification (
    id UUID PRIMARY KEY,
    ai_system_id UUID NOT NULL UNIQUE REFERENCES ai_system(id),
    auto_class VARCHAR(16) NOT NULL,
    validated_class VARCHAR(16),
    validated_by_uid VARCHAR(128),
    validated_at TIMESTAMPTZ,
    justification TEXT,
    overridden BOOLEAN NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_risk_classification_auto CHECK (auto_class IN ('LOW', 'MEDIUM', 'HIGH')),
    CONSTRAINT ck_risk_classification_validated CHECK (
        validated_class IS NULL OR validated_class IN ('LOW', 'MEDIUM', 'HIGH')
    )
);

CREATE TABLE requirement (
    id UUID PRIMARY KEY,
    ai_system_id UUID NOT NULL REFERENCES ai_system(id),
    code VARCHAR(40) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    comment TEXT,
    checked_by_uid VARCHAR(128),
    checked_at TIMESTAMPTZ,
    CONSTRAINT uq_requirement_ai_code UNIQUE (ai_system_id, code),
    CONSTRAINT ck_requirement_code CHECK (code IN (
        'RESPONSIBILITY', 'EXPLAINABILITY', 'HUMAN_OVERSIGHT', 'PRIOR_CERTIFICATION'
    )),
    CONSTRAINT ck_requirement_status CHECK (status IN ('PENDING', 'COMPLIANT', 'NON_COMPLIANT'))
);
CREATE INDEX ix_requirement_ai_system_id ON requirement(ai_system_id);

CREATE TABLE impact_analysis (
    id UUID PRIMARY KEY,
    ai_system_id UUID NOT NULL REFERENCES ai_system(id),
    content TEXT NOT NULL,
    cndp_opinion TEXT,
    cndp_opinion_at TIMESTAMPTZ,
    created_by_uid VARCHAR(128) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_impact_analysis_ai_system_id ON impact_analysis(ai_system_id);

CREATE TABLE notification (
    id UUID PRIMARY KEY,
    recipient_uid VARCHAR(128) NOT NULL,
    type VARCHAR(40) NOT NULL,
    ai_system_id UUID NOT NULL REFERENCES ai_system(id),
    message TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at TIMESTAMPTZ,
    CONSTRAINT ck_notification_type CHECK (type IN (
        'REFUSAL', 'REGISTERED', 'CERTIFICATION_INVITATION', 'INCOMPLETE_DECLARATION'
    ))
);
CREATE INDEX ix_notification_recipient_created ON notification(recipient_uid, created_at DESC);

CREATE TABLE audit_event (
    id BIGSERIAL PRIMARY KEY,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    actor_uid VARCHAR(128) NOT NULL,
    actor_roles JSONB NOT NULL,
    action VARCHAR(64) NOT NULL,
    entity_type VARCHAR(64) NOT NULL,
    entity_id UUID NOT NULL,
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    correlation_id VARCHAR(64) NOT NULL
);
CREATE INDEX ix_audit_event_entity_time ON audit_event(entity_type, entity_id, occurred_at);

CREATE FUNCTION reject_audit_event_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_event is append-only';
END;
$$;
CREATE TRIGGER trg_audit_event_append_only
    BEFORE UPDATE OR DELETE ON audit_event
    FOR EACH ROW EXECUTE FUNCTION reject_audit_event_mutation();
