"""Tests des étapes 1-2 : bundle DPI (contrat) + migration additive « cible DPI ».

Isolation des tests de migration
--------------------------------
Les tests de migration créent une base PostgreSQL **JETABLE** dédiée
(``CREATE DATABASE hdh_cible_test_<aléa>``) sur le serveur pointé par
``TEST_DATABASE_URL``, puis la suppriment (``DROP DATABASE``). La base de
développement partagée n'est donc **jamais** modifiée. Si le rôle ne dispose pas
du droit ``CREATEDB``, ces tests sont **ignorés** (``pytest.skip``) au lieu
d'écrire ailleurs.

Les tests JSON / parité de marqueurs ne nécessitent aucune base.
"""

from __future__ import annotations

import json
import os
import pathlib
import re
import uuid

import psycopg
import pytest

RACINE = pathlib.Path(__file__).resolve().parent.parent
SQL_SCHEMA = RACINE / "db" / "omop_schema.sql"
SQL_MIGRATION = RACINE / "db" / "migrations" / "002_cible_dpi.sql"
DOSSIER_DPI = RACINE / "data" / "samples" / "dpi"

TEST_DB = os.environ.get("TEST_DATABASE_URL",
                         "postgresql://hdh:change_me@localhost:5432/hdh")

REGIONS = ("region_fes", "region_rabat", "region_tanger")

TYPES_ATTENDUS = (
    "Patient", "Organization", "Encounter", "Condition", "Observation",
    "Procedure", "MedicationRequest", "MedicationDispense",
    "AllergyIntolerance", "Composition", "DocumentReference", "DiagnosticReport",
)


# ---------------------------------------------------------------------------
# Utilitaires SQL
# ---------------------------------------------------------------------------
def _decouper_sql(sql: str) -> list[str]:
    """Découpe un script SQL en instructions.

    Respecte les commentaires ``--``, les chaînes ``'...'`` (y compris ``''``) et
    le dollar-quoting (``$$`` / ``$tag$``).
    """
    instructions: list[str] = []
    tampon: list[str] = []
    i, n = 0, len(sql)
    while i < n:
        c = sql[i]
        if c == "-" and i + 1 < n and sql[i + 1] == "-":
            fin = sql.find("\n", i)
            fin = n if fin == -1 else fin + 1
            tampon.append(sql[i:fin])
            i = fin
            continue
        if c == "'":
            j = i + 1
            while j < n:
                if sql[j] == "'":
                    if j + 1 < n and sql[j + 1] == "'":
                        j += 2
                        continue
                    j += 1
                    break
                j += 1
            tampon.append(sql[i:j])
            i = j
            continue
        if c == "$":
            j = i + 1
            while j < n and (sql[j].isalnum() or sql[j] == "_"):
                j += 1
            if j < n and sql[j] == "$":
                tag = sql[i:j + 1]
                k = sql.find(tag, j + 1)
                assert k != -1, f"dollar-quote non fermé : {tag}"
                tampon.append(sql[i:k + len(tag)])
                i = k + len(tag)
                continue
        if c == ";":
            instr = "".join(tampon).strip()
            if instr:
                instructions.append(instr)
            tampon = []
            i += 1
            continue
        tampon.append(c)
        i += 1
    reste = "".join(tampon).strip()
    if reste:
        instructions.append(reste)
    return instructions


def _a_du_sql(instr: str) -> bool:
    """Vrai si l'instruction contient au moins une ligne non-commentaire."""
    for ligne in instr.splitlines():
        s = ligne.strip()
        if s and not s.startswith("--"):
            return True
    return False


def _appliquer(conn, chemin_sql: pathlib.Path) -> None:
    for instr in _decouper_sql(chemin_sql.read_text(encoding="utf-8")):
        if _a_du_sql(instr):
            conn.execute(instr)


def _table_existe(conn, schema: str, table: str) -> bool:
    return conn.execute(
        "SELECT 1 FROM information_schema.tables "
        "WHERE table_schema = %s AND table_name = %s",
        (schema, table),
    ).fetchone() is not None


def _colonne_existe(conn, schema: str, table: str, colonne: str) -> bool:
    return conn.execute(
        "SELECT 1 FROM information_schema.columns "
        "WHERE table_schema = %s AND table_name = %s AND column_name = %s",
        (schema, table, colonne),
    ).fetchone() is not None


# ---------------------------------------------------------------------------
# Base jetable (jamais la base partagée)
# ---------------------------------------------------------------------------
@pytest.fixture(scope="module")
def dsn_jetable() -> str:
    nom = "hdh_cible_test_" + uuid.uuid4().hex[:10]
    try:
        with psycopg.connect(TEST_DB, autocommit=True) as c:
            c.execute(f'CREATE DATABASE "{nom}"')
    except psycopg.Error as e:  # pragma: no cover - dépend des droits du serveur
        pytest.skip(f"Base jetable impossible à créer (droit CREATEDB requis) : {e}")

    info = psycopg.conninfo.conninfo_to_dict(TEST_DB)
    info["dbname"] = nom
    dsn = psycopg.conninfo.make_conninfo(**info)
    try:
        yield dsn
    finally:
        with psycopg.connect(TEST_DB, autocommit=True) as c:
            try:
                c.execute(f'DROP DATABASE IF EXISTS "{nom}" WITH (FORCE)')
            except psycopg.Error:  # pragma: no cover - PostgreSQL < 13
                c.execute(f'DROP DATABASE IF EXISTS "{nom}"')


# ---------------------------------------------------------------------------
# ÉTAPE 2 — migration
# ---------------------------------------------------------------------------
def test_migration_idempotente_et_donnees_conservees(dsn_jetable: str) -> None:
    with psycopg.connect(dsn_jetable, autocommit=True) as c:
        # base « neuve » telle que chargée par le montage docker
        _appliquer(c, SQL_SCHEMA)

        # une base déjà peuplée : on insère une personne avant la migration
        c.execute(
            "INSERT INTO region_fes.person "
            "(person_source_value, gender_concept_id, tranche_age) "
            "VALUES ('P-TEST0001', 8507, '40-44')"
        )

        # 1re puis 2e application : aucune erreur, aucune donnée perdue
        _appliquer(c, SQL_MIGRATION)
        _appliquer(c, SQL_MIGRATION)

        n = c.execute(
            "SELECT count(*) FROM region_fes.person "
            "WHERE person_source_value = 'P-TEST0001'"
        ).fetchone()[0]
        assert n == 1

        # colonne ajoutée sans toucher aux colonnes existantes
        for region in REGIONS:
            assert _colonne_existe(c, region, "person", "year_of_birth")
            assert _colonne_existe(c, region, "person", "tranche_age")  # conservée
            assert _colonne_existe(c, region, "drug_exposure", "days_supply")
            assert _colonne_existe(c, region, "drug_exposure", "quantity")  # existante
            assert _table_existe(c, region, "care_site")
            assert _table_existe(c, region, "procedure_occurrence")

        # schéma admin
        assert _table_existe(c, "admin", "journal_ingestion")
        assert _table_existe(c, "admin", "anomalies")


def test_migration_seule_sur_base_deja_migree(dsn_jetable: str) -> None:
    """Rejouer la migration sur une base déjà migrée (2e connexion) ne casse rien."""
    with psycopg.connect(dsn_jetable, autocommit=True) as c:
        _appliquer(c, SQL_MIGRATION)
        assert _table_existe(c, "admin", "anomalies")
        for region in REGIONS:
            assert _table_existe(c, region, "procedure_occurrence")


# ---------------------------------------------------------------------------
# ÉTAPE 2 — parité du bloc dupliqué
# ---------------------------------------------------------------------------
def _bloc_cible(chemin: pathlib.Path) -> str:
    texte = chemin.read_text(encoding="utf-8")
    m = re.search(r"(?m)^-- BEGIN CIBLE_DPI[ \t]*$(.*?)^-- END CIBLE_DPI[ \t]*$",
                  texte, re.S)
    assert m, f"marqueurs CIBLE_DPI absents dans {chemin}"
    return m.group(1).strip()


def test_bloc_cible_identique_dans_les_deux_fichiers() -> None:
    assert _bloc_cible(SQL_SCHEMA) == _bloc_cible(SQL_MIGRATION)


# ---------------------------------------------------------------------------
# ÉTAPE 1 — bundles
# ---------------------------------------------------------------------------
def _charger(nom: str) -> dict:
    return json.loads((DOSSIER_DPI / nom).read_text(encoding="utf-8"))


def _types(bundle: dict) -> list[str]:
    return [e["resource"]["resourceType"] for e in bundle["entry"]]


def test_fichiers_dpi_presents() -> None:
    for nom in ("bundle_dpi_complet.json", "bundle_illisible.json",
                "bundle_sans_patient.json", "ATTENDU.md", "README.md"):
        assert (DOSSIER_DPI / nom).exists(), nom


def test_bundle_complet_type_collection() -> None:
    b = _charger("bundle_dpi_complet.json")
    assert b["resourceType"] == "Bundle"
    assert b["type"] == "collection"


def test_bundle_complet_contient_les_types_attendus() -> None:
    types = _types(_charger("bundle_dpi_complet.json"))
    for t in TYPES_ATTENDUS:
        assert t in types, f"type manquant : {t}"
    assert types.count("Organization") >= 3
    assert types.count("Encounter") >= 3
    assert types.count("Condition") >= 2


def test_bundle_complet_respecte_les_regles_de_forme() -> None:
    b = _charger("bundle_dpi_complet.json")
    res = {e["resource"]["id"]: e["resource"] for e in b["entry"]}

    # INS uniquement sur le Patient, jamais stocké ailleurs
    patient = res["pat-001"]
    assert patient["identifier"][0]["system"] == "urn:ma:ins"
    assert patient["identifier"][0]["value"] == "INS-0000000001"

    # Condition chronique SANS encounter, diagnostic AVEC encounter
    assert "encounter" not in res["cond-pat001-01"]
    assert res["dx-cons042-01"]["encounter"]["reference"] == "Encounter/cons-042"

    # tension artérielle en chaîne
    assert res["obs-cons042-02"]["valueString"] == "140/90 mmHg"

    # dispensation : code propre ≠ prescription + prescription liée
    assert (res["disp-pres108-01"]["medicationCodeableConcept"]["coding"][0]["code"]
            != res["pres-108"]["medicationCodeableConcept"]["coding"][0]["code"])
    assert res["disp-pres108-01"]["authorizingPrescription"][0]["reference"] \
        == "MedicationRequest/pres-108"

    # participant non FHIR
    participant = res["cons-042"]["participant"][0]["individual"]
    assert {"nom", "prenom", "specialite"} <= set(participant)


def test_pharm_tet_absent_des_entry_mais_reference() -> None:
    b = _charger("bundle_dpi_complet.json")
    for e in b["entry"]:
        assert e["resource"].get("id") != "PHARM-TET-012"
        assert "PHARM-TET-012" not in e.get("fullUrl", "")
    dispense = next(
        e["resource"] for e in b["entry"]
        if e["resource"]["resourceType"] == "MedicationDispense"
    )
    assert dispense["performer"][0]["actor"]["reference"] == "Organization/PHARM-TET-012"


def test_bundle_illisible_nest_pas_un_bundle() -> None:
    b = _charger("bundle_illisible.json")
    assert b.get("resourceType") != "Bundle"


def test_bundle_sans_patient_est_un_bundle_valide() -> None:
    b = _charger("bundle_sans_patient.json")
    assert b["resourceType"] == "Bundle"
    assert b["type"] == "collection"
    assert "Patient" not in _types(b)
