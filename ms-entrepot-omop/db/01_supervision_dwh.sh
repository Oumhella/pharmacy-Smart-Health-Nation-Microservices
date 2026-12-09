#!/bin/sh
set -eu

if [ -z "${COLLECTE_HDH_PASSWORD:-}" ]; then
    echo "ERREUR : la variable d'environnement COLLECTE_HDH_PASSWORD est absente ou vide." >&2
    exit 1
fi

psql -v ON_ERROR_STOP=1 -v collecte_pwd="$COLLECTE_HDH_PASSWORD" --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'EOSQL'
CREATE SCHEMA IF NOT EXISTS dwh;
CREATE SCHEMA IF NOT EXISTS admin;

CREATE TABLE IF NOT EXISTS dwh.element_catalogue (
    source      text NOT NULL,
    code        text NOT NULL,
    libelle     text NOT NULL,
    affichage   text,
    description text,
    PRIMARY KEY (source, code)
);

CREATE TABLE IF NOT EXISTS dwh.fait_element (
    id          bigserial PRIMARY KEY,
    source      text NOT NULL,
    code        text NOT NULL,
    donnees     jsonb NOT NULL,
    collecte_le timestamptz NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_fait_element_source_code_collecte_le
    ON dwh.fait_element (source, code, collecte_le DESC);

CREATE TABLE IF NOT EXISTS admin.journal_collecte (
    id          bigserial PRIMARY KEY,
    collecte_le timestamptz NOT NULL DEFAULT now(),
    source      text NOT NULL,
    statut      text NOT NULL CHECK (statut IN ('ok', 'echec', 'rejete')),
    nb_elements integer,
    duree_ms    integer,
    erreur      text
);

CREATE TABLE IF NOT EXISTS admin.journal_supervision (
    id        bigserial PRIMARY KEY,
    appele_le timestamptz NOT NULL DEFAULT now(),
    client_sub text,
    route     text NOT NULL,
    source    text
);

CREATE TABLE IF NOT EXISTS admin.rapport_qualite (
    id           bigserial PRIMARY KEY,
    date         timestamptz NOT NULL DEFAULT now(),
    region       text NOT NULL,
    table_cible  text NOT NULL,
    regle        text NOT NULL,
    nb_lignes    bigint NOT NULL,
    nb_anomalies bigint NOT NULL,
    bloquant     boolean NOT NULL DEFAULT false
);

CREATE INDEX IF NOT EXISTS idx_rapport_qualite_date_region
    ON admin.rapport_qualite (date DESC, region);

SELECT set_config('app.collecte_pwd', :'collecte_pwd', false);

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'collecte_hdh') THEN
        EXECUTE format('CREATE ROLE collecte_hdh LOGIN PASSWORD %L', current_setting('app.collecte_pwd'));
    END IF;
END $$;

REVOKE ALL ON SCHEMA dwh, admin FROM PUBLIC;

GRANT USAGE ON SCHEMA dwh, admin TO collecte_hdh;
GRANT SELECT, INSERT ON ALL TABLES IN SCHEMA dwh TO collecte_hdh;
GRANT UPDATE ON dwh.element_catalogue TO collecte_hdh;
GRANT USAGE ON ALL SEQUENCES IN SCHEMA dwh TO collecte_hdh;
GRANT SELECT, INSERT ON admin.journal_collecte TO collecte_hdh;
GRANT USAGE ON SEQUENCE admin.journal_collecte_id_seq TO collecte_hdh;
EOSQL
