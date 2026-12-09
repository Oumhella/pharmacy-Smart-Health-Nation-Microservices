-- ms-recherche : schéma initial (projets de recherche, décisions du comité, journal d'audit).

CREATE TABLE projet (
    id                  BIGSERIAL PRIMARY KEY,
    titre               VARCHAR(255)  NOT NULL,
    description         TEXT          NOT NULL,
    objectif            TEXT,
    perimetre           TEXT,                      -- périmètre de recherche (critères, régions, période)
    chercheur_id        VARCHAR(100)  NOT NULL,    -- "sub" du JWT INS
    statut              VARCHAR(30)   NOT NULL,
    date_soumission     TIMESTAMPTZ   NOT NULL DEFAULT now(),
    date_mise_a_jour    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_projet_statut ON projet (statut);
CREATE INDEX idx_projet_chercheur ON projet (chercheur_id);

CREATE TABLE decision_comite (
    id                  BIGSERIAL PRIMARY KEY,
    projet_id           BIGINT        NOT NULL REFERENCES projet (id),
    type_decision       VARCHAR(20)   NOT NULL,    -- ACCEPTE / REFUSE
    commentaire         TEXT,
    membre_comite_id    VARCHAR(100)  NOT NULL,    -- "sub" du JWT INS
    date_decision       TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_decision_projet ON decision_comite (projet_id);

CREATE TABLE journal_audit (
    id                  BIGSERIAL PRIMARY KEY,
    acteur_id           VARCHAR(100)  NOT NULL,
    role                VARCHAR(50),
    action              VARCHAR(100)  NOT NULL,
    ressource           VARCHAR(255),
    details             TEXT,
    date_action         TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_audit_acteur ON journal_audit (acteur_id);
