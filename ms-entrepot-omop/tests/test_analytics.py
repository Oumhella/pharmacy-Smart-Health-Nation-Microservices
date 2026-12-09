"""Tests de l'étape 7 (sous-étape 3B) : confidentialité des vues Analytics.

Objet
-----
Vérifier que ``analytics.v_hba1c_par_region`` masque **toutes** ses colonnes
statistiques (``nb_mesures``, ``nb_patients``, ``valeur_moyenne``,
``valeur_mediane``, ``mesures_hors_plage``) tant que l'effectif patient distinct
est inférieur à 5, et les conserve à partir de 5 patients inclus. Vérifier aussi
que les vues de prévalence masquent les petits effectifs, n'exposent aucun
identifiant individuel et conservent la déduplication nationale
(``COUNT(DISTINCT person_id)``).

Isolation
---------
Les tests créent une base PostgreSQL **JETABLE** dédiée
(``CREATE DATABASE hdh_analytics_test_<aléa>``) sur le serveur pointé par
``TEST_DATABASE_URL``, puis la suppriment (``DROP DATABASE``). La base partagée
n'est donc **jamais** modifiée. Si le rôle ne dispose pas du droit ``CREATEDB``,
les tests sont **ignorés** (``pytest.skip``) au lieu d'écrire ailleurs.

Schéma appliqué dans la base jetable :
    * ``db/omop_schema.sql``            -> schémas ``region_*``, ``admin``, ``vocab``
    * ``db/migrations/004_analytics.sql`` -> schéma ``analytics`` + vues
"""

from __future__ import annotations

import os
import pathlib
import uuid

import psycopg
import pytest
from psycopg import sql

RACINE = pathlib.Path(__file__).resolve().parent.parent
SQL_SCHEMA = RACINE / "db" / "omop_schema.sql"
SQL_ANALYTICS = RACINE / "db" / "migrations" / "004_analytics.sql"

TEST_DB = os.environ.get("TEST_DATABASE_URL",
                         "postgresql://hdh:change_me@localhost:5432/hdh")

REGIONS = ("region_fes", "region_rabat", "region_tanger")

# Colonnes considérées comme identifiantes si elles apparaissaient dans `analytics`.
COLONNES_INTERDITES = frozenset({
    "person_id", "person_source_value", "pseudonyme", "ins",
    "id_ressource_fhir", "etablissement_id",
})

VUES_ATTENDUES = frozenset({
    "v_ingestion_par_jour", "v_ingestion_synthese", "v_patients_par_region",
    "v_prevalence_par_pathologie", "v_hba1c_par_region", "v_anomalies_resume",
})


# ---------------------------------------------------------------------------
# Utilitaires SQL (découpage tolérant aux commentaires, chaînes et $$-quoting)
# ---------------------------------------------------------------------------
def _decouper_sql(sql_texte: str) -> list[str]:
    instructions: list[str] = []
    tampon: list[str] = []
    i, n = 0, len(sql_texte)
    while i < n:
        c = sql_texte[i]
        if c == "-" and i + 1 < n and sql_texte[i + 1] == "-":
            fin = sql_texte.find("\n", i)
            fin = n if fin == -1 else fin + 1
            tampon.append(sql_texte[i:fin])
            i = fin
            continue
        if c == "'":
            j = i + 1
            while j < n:
                if sql_texte[j] == "'":
                    if j + 1 < n and sql_texte[j + 1] == "'":
                        j += 2
                        continue
                    j += 1
                    break
                j += 1
            tampon.append(sql_texte[i:j])
            i = j
            continue
        if c == "$":
            j = i + 1
            while j < n and (sql_texte[j].isalnum() or sql_texte[j] == "_"):
                j += 1
            if j < n and sql_texte[j] == "$":
                tag = sql_texte[i:j + 1]
                k = sql_texte.find(tag, j + 1)
                assert k != -1, f"dollar-quote non fermé : {tag}"
                tampon.append(sql_texte[i:k + len(tag)])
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
    for ligne in instr.splitlines():
        s = ligne.strip()
        if s and not s.startswith("--"):
            return True
    return False


def _appliquer(conn, chemin_sql: pathlib.Path) -> None:
    for instr in _decouper_sql(chemin_sql.read_text(encoding="utf-8")):
        if _a_du_sql(instr):
            conn.execute(instr)


# ---------------------------------------------------------------------------
# Base jetable (jamais la base partagée)
# ---------------------------------------------------------------------------
@pytest.fixture(scope="module")
def dsn_jetable() -> str:
    nom = "hdh_analytics_test_" + uuid.uuid4().hex[:10]
    try:
        with psycopg.connect(TEST_DB, autocommit=True) as c:
            c.execute(f'CREATE DATABASE "{nom}"')
    except psycopg.Error as e:  # pragma: no cover - dépend des droits du serveur
        pytest.skip(f"Base jetable impossible à créer (droit CREATEDB requis) : {e}")

    info = psycopg.conninfo.conninfo_to_dict(TEST_DB)
    info["dbname"] = nom
    dsn = psycopg.conninfo.make_conninfo(**info)

    with psycopg.connect(dsn, autocommit=True) as c:
        _appliquer(c, SQL_SCHEMA)      # region_*, admin, vocab
        _appliquer(c, SQL_ANALYTICS)   # analytics + vues

    try:
        yield dsn
    finally:
        with psycopg.connect(TEST_DB, autocommit=True) as c:
            try:
                c.execute(f'DROP DATABASE IF EXISTS "{nom}" WITH (FORCE)')
            except psycopg.Error:  # pragma: no cover - PostgreSQL < 13
                c.execute(f'DROP DATABASE IF EXISTS "{nom}"')


@pytest.fixture()
def conn(dsn_jetable: str):
    """Connexion à la base jetable, tables régionales vidées avant chaque test."""
    with psycopg.connect(dsn_jetable, autocommit=True) as c:
        c.execute(sql.SQL("TRUNCATE {} CASCADE").format(
            sql.SQL(", ").join(
                sql.SQL("{}.person").format(sql.Identifier(r)) for r in REGIONS
            )
        ))
        yield c


# ---------------------------------------------------------------------------
# Jeux de données
# ---------------------------------------------------------------------------
def _ajouter_personne(c, region: str, person_id: int) -> None:
    c.execute(
        sql.SQL(
            "INSERT INTO {}.person "
            "(person_id, person_source_value, gender_concept_id, tranche_age) "
            "VALUES (%s, %s, 8507, '40-44')"
        ).format(sql.Identifier(region)),
        (person_id, f"P-TEST{person_id:04d}"),
    )


def _ajouter_mesure(c, region: str, person_id: int, valeur: float) -> None:
    c.execute(
        sql.SQL(
            "INSERT INTO {}.measurement "
            "(person_id, measurement_source_value, unit_source_value, value_as_number) "
            "VALUES (%s, 'http://loinc.org|4548-4', %s, %s)"
        ).format(sql.Identifier(region)),
        (person_id, "%", valeur),
    )


def _ajouter_condition(c, region: str, person_id: int,
                       concept_id: int = 320128, source: str = "icd10|I10") -> None:
    c.execute(
        sql.SQL(
            "INSERT INTO {}.condition_occurrence "
            "(person_id, condition_concept_id, condition_source_value) "
            "VALUES (%s, %s, %s)"
        ).format(sql.Identifier(region)),
        (person_id, concept_id, source),
    )


def _lire_hba1c(c, region):
    """Retourne (nb_mesures, nb_patients, moyenne, mediane, hors_plage) pour un niveau."""
    return c.execute(
        "SELECT nb_mesures, nb_patients, valeur_moyenne, valeur_mediane, mesures_hors_plage "
        "FROM analytics.v_hba1c_par_region WHERE region IS NOT DISTINCT FROM %s",
        (region,),
    ).fetchone()


def _nb_patients_region(c, region):
    return c.execute(
        "SELECT nb_patients FROM analytics.v_patients_par_region "
        "WHERE region IS NOT DISTINCT FROM %s",
        (region,),
    ).fetchone()[0]


# ---------------------------------------------------------------------------
# 1. HbA1c — masquage sous le seuil de 5 patients
# ---------------------------------------------------------------------------
def test_hba1c_1_patient_toutes_colonnes_masquees(conn) -> None:
    _ajouter_personne(conn, "region_fes", 1001)
    _ajouter_mesure(conn, "region_fes", 1001, 5.5)
    _ajouter_mesure(conn, "region_fes", 1001, 25.0)  # hors plage 3–20

    nb_mesures, nb_patients, moyenne, mediane, hors = _lire_hba1c(conn, "region_fes")
    assert nb_mesures is None
    assert nb_patients is None
    assert moyenne is None
    assert mediane is None
    assert hors is None


def test_hba1c_4_patients_toutes_colonnes_masquees(conn) -> None:
    for pid in (2001, 2002, 2003, 2004):
        _ajouter_personne(conn, "region_rabat", pid)
        _ajouter_mesure(conn, "region_rabat", pid, 6.0)

    nb_mesures, nb_patients, moyenne, mediane, hors = _lire_hba1c(conn, "region_rabat")
    assert (nb_mesures, nb_patients, moyenne, mediane, hors) == (None, None, None, None, None)


def test_hba1c_5_patients_statistiques_conservees(conn) -> None:
    patients = (3001, 3002, 3003, 3004, 3005)
    for pid in patients:
        _ajouter_personne(conn, "region_tanger", pid)
    for pid, valeur in zip(patients, (5.0, 5.5, 6.0, 6.5, 7.0)):
        _ajouter_mesure(conn, "region_tanger", pid, valeur)

    nb_mesures, nb_patients, moyenne, mediane, hors = _lire_hba1c(conn, "region_tanger")
    assert nb_patients == 5
    assert nb_mesures == 5
    assert hors == 0                       # colonne conservée (et non NULL)
    assert moyenne is not None and float(moyenne) == 6.0
    assert mediane is not None and float(mediane) == 6.0
    # la ligne nationale (region IS NULL) est bien présente
    assert _lire_hba1c(conn, None) is not None


def test_hba1c_plus_de_5_patients_statistiques_conservees(conn) -> None:
    for pid in (4001, 4002, 4003, 4004, 4005, 4006):
        _ajouter_personne(conn, "region_fes", pid)
        _ajouter_mesure(conn, "region_fes", pid, 6.0)

    nb_mesures, nb_patients, moyenne, mediane, hors = _lire_hba1c(conn, "region_fes")
    assert nb_patients == 6
    assert nb_mesures == 6
    assert hors == 0
    assert moyenne is not None and mediane is not None


# ---------------------------------------------------------------------------
# 2. Prévalence — masquage, déduplication nationale, pas d'identifiant
# ---------------------------------------------------------------------------
def test_prevalence_effectifs_inferieurs_a_5_masques(conn) -> None:
    _ajouter_personne(conn, "region_fes", 5001)
    _ajouter_condition(conn, "region_fes", 5001)
    for pid in (6001, 6002, 6003, 6004):
        _ajouter_personne(conn, "region_rabat", pid)
        _ajouter_condition(conn, "region_rabat", pid)

    # dénominateur
    assert _nb_patients_region(conn, "region_fes") is None
    assert _nb_patients_region(conn, "region_rabat") is None

    # numérateur : la pathologie reste listée mais son effectif est masqué
    nb = conn.execute(
        "SELECT nb_patients FROM analytics.v_prevalence_par_pathologie "
        "WHERE region = 'region_rabat' AND condition_source_value = 'icd10|I10'"
    ).fetchone()[0]
    assert nb is None


def test_prevalence_dedup_nationale_conservee(conn) -> None:
    # même person_id présent dans deux régions (patient suivi dans les deux)
    for region in ("region_fes", "region_rabat"):
        _ajouter_personne(conn, region, 9001)
        _ajouter_condition(conn, region, 9001)
    # 4 patients de plus, uniquement à Fès
    for pid in (9002, 9003, 9004, 9005):
        _ajouter_personne(conn, "region_fes", pid)
        _ajouter_condition(conn, "region_fes", pid)

    assert _nb_patients_region(conn, None) == 5            # 9001..9005 dédupliqué
    assert _nb_patients_region(conn, "region_fes") == 5
    assert _nb_patients_region(conn, "region_rabat") is None  # 1 patient -> masqué


def test_aucune_colonne_identifiante_dans_analytics(conn) -> None:
    colonnes = {
        r[0] for r in conn.execute(
            "SELECT column_name FROM information_schema.columns "
            "WHERE table_schema = 'analytics'"
        ).fetchall()
    }
    assert colonnes.isdisjoint(COLONNES_INTERDITES)


def test_six_vues_analytics_presentes(conn) -> None:
    vues = {
        r[0] for r in conn.execute(
            "SELECT table_name FROM information_schema.views "
            "WHERE table_schema = 'analytics'"
        ).fetchall()
    }
    assert vues == VUES_ATTENDUES


# ---------------------------------------------------------------------------
# 3. Migration additive et idempotente
# ---------------------------------------------------------------------------
def test_migration_idempotente(conn) -> None:
    _appliquer(conn, SQL_ANALYTICS)  # 2e application sur une base déjà migrée
    assert conn.execute(
        "SELECT count(*) FROM analytics.v_hba1c_par_region"
    ).fetchone()[0] >= 1
