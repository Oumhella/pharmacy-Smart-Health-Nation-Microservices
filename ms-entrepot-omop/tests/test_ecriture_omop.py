"""
Tests de l'écriture idempotente en base (étape 5A).

Base PostgreSQL **JETABLE** dédiée (``CREATE DATABASE hdh_ecriture_test_<aléa>``),
créée sur le serveur pointé par ``TEST_DATABASE_URL`` puis supprimée. La base
partagée n'est jamais modifiée ; si le rôle n'a pas le droit ``CREATEDB``, les
tests sont ignorés.

Aucune dépendance au vocabulaire chargé : les ``concept_id`` sont fournis en dur.
Aucun pseudonyme n'est écrit en dur : il est toujours calculé par
``pseudonymiser()``.
"""

from __future__ import annotations

import concurrent.futures
import json
import os
import pathlib
import uuid

import psycopg
import pytest
from psycopg import sql

from app.services.conversion_dpi import TABLES, ResultatConversion, convertir, id_deterministe
from app.services.ecriture_omop import (
    COLONNES,
    ORDRE_SUPPRESSION,
    ErreurEcriture,
    ecrire_conversion,
)
from app.services.lecture_bundle import lire_bundle
from app.services.pseudonymisation import pseudonymiser
from app.services.routage_ressources import router_ressources, vider_caches

RACINE = pathlib.Path(__file__).resolve().parent.parent
SQL_SCHEMA = RACINE / "db" / "omop_schema.sql"
SAMPLES_DPI = RACINE / "data" / "samples" / "dpi"

TEST_DB = os.environ.get("TEST_DATABASE_URL",
                         "postgresql://hdh:change_me@localhost:5432/hdh")
REGIONS = ("region_fes", "region_rabat", "region_tanger")

# Tables portées par un patient (hors ``person``) et ``care_site`` (partagé).
TABLES_PATIENT = ("visit_occurrence", "condition_occurrence", "measurement",
                  "drug_exposure", "procedure_occurrence")

# Comptages de référence pour le dossier réel : data/samples/dpi/ATTENDU.md.
ATTENDU = {
    "region_rabat": {
        "person": 1, "care_site": 1, "visit_occurrence": 1, "condition_occurrence": 2,
        "measurement": 2, "drug_exposure": 2, "procedure_occurrence": 1,
    },
    "region_tanger": {
        "person": 1, "care_site": 1, "visit_occurrence": 2, "condition_occurrence": 1,
        "measurement": 2, "drug_exposure": 0, "procedure_occurrence": 0,
    },
}


# ---------------------------------------------------------------------------
# Utilitaires SQL (identiques à tests/test_cible_dpi.py)
# ---------------------------------------------------------------------------
def _decouper_sql(sql_texte: str) -> list[str]:
    """Découpe un script SQL en instructions (commentaires, chaînes, dollar-quote)."""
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
# Fixtures
# ---------------------------------------------------------------------------
@pytest.fixture(scope="module")
def schema() -> str:
    """Base jetable avec le schéma OMOP appliqué (jamais la base partagée)."""
    nom = "hdh_ecriture_test_" + uuid.uuid4().hex[:10]
    try:
        with psycopg.connect(TEST_DB, autocommit=True) as c:
            c.execute(f'CREATE DATABASE "{nom}"')
    except psycopg.Error as e:  # pragma: no cover - dépend des droits du serveur
        pytest.skip(f"Base jetable impossible à créer (droit CREATEDB requis) : {e}")

    info = psycopg.conninfo.conninfo_to_dict(TEST_DB)
    info["dbname"] = nom
    dsn = psycopg.conninfo.make_conninfo(**info)
    try:
        with psycopg.connect(dsn, autocommit=True) as c:
            _appliquer(c, SQL_SCHEMA)
        yield dsn
    finally:
        with psycopg.connect(TEST_DB, autocommit=True) as c:
            try:
                c.execute(f'DROP DATABASE IF EXISTS "{nom}" WITH (FORCE)')
            except psycopg.Error:  # pragma: no cover - PostgreSQL < 13
                c.execute(f'DROP DATABASE IF EXISTS "{nom}"')


@pytest.fixture(autouse=True)
def _cle_pseudonyme(monkeypatch):
    monkeypatch.setenv("PSEUDONYM_KEY", "cle-de-test-ecriture-omop")


@pytest.fixture(autouse=True)
def _caches_propres():
    vider_caches()
    yield
    vider_caches()


# ---------------------------------------------------------------------------
# Utilitaires de test
# ---------------------------------------------------------------------------
def _charger(nom: str) -> dict:
    with open(SAMPLES_DPI / nom, encoding="utf-8") as flux:
        return json.load(flux)


def faux_concept(code, systeme):
    return {
        "E11.9": 1, "44054006": 2, "8867-4": 3, "85354-9": 4, "33756-8": 5,
        "430193006": 6, "A10BA02": 7, "A10BB12": 8,
    }.get(str(code), 0)


def _resultat_reel() -> ResultatConversion:
    bundle_lu = lire_bundle(_charger("bundle_dpi_complet.json"))
    routage = router_ressources(bundle_lu)
    return convertir(bundle_lu, routage, concept_fn=faux_concept)


def _pseudo_et_id(ins: str):
    pseudo = pseudonymiser(ins)
    return pseudo, id_deterministe("person", pseudo)


def _ligne_person(person_id, pseudo):
    return {
        "person_id": person_id, "person_source_value": pseudo,
        "gender_concept_id": 8507, "year_of_birth": 1980, "tranche_age": "40-44",
    }


def _care_site(id_fhir, etablissement, source_id=None):
    return {
        "care_site_id": id_deterministe("care_site", id_fhir),
        "care_site_source_value": etablissement,
        "care_site_source_id": id_fhir if source_id is None else source_id,
    }


def _visite(person_id, id_fhir, concept=9202, etablissement="CHU-RAB-01"):
    return {
        "visit_occurrence_id": id_deterministe("visit_occurrence", id_fhir),
        "person_id": person_id, "visit_concept_id": concept,
        "visit_start_datetime": "2026-01-10T09:00:00+01:00",
        "visit_end_datetime": "2026-01-10T09:30:00+01:00",
        "visit_source_value": id_fhir, "care_site_source_value": etablissement,
    }


def _condition(person_id, id_fhir, visit_id):
    return {
        "condition_occurrence_id": id_deterministe("condition_occurrence", id_fhir),
        "person_id": person_id, "visit_occurrence_id": visit_id,
        "condition_concept_id": 2, "condition_start_datetime": "2026-01-10T09:00:00+01:00",
        "condition_source_value": "http://snomed.info/sct|44054006",
    }


def _mesure(person_id, id_fhir, visit_id):
    return {
        "measurement_id": id_deterministe("measurement", id_fhir),
        "person_id": person_id, "visit_occurrence_id": visit_id,
        "measurement_concept_id": 3, "measurement_datetime": "2026-01-10T09:10:00+01:00",
        "value_as_number": 78, "unit_source_value": "/min",
        "measurement_source_value": "http://loinc.org|8867-4",
    }


def _medicament(person_id, id_fhir, visit_id):
    return {
        "drug_exposure_id": id_deterministe("drug_exposure", id_fhir),
        "person_id": person_id, "visit_occurrence_id": visit_id,
        "drug_concept_id": 7, "drug_exposure_start_datetime": "2026-01-10",
        "drug_exposure_end_datetime": "2026-02-09", "drug_type_concept_id": 32838,
        "drug_source_value": "http://www.whocc.no/atc|A10BA02", "days_supply": 30,
    }


def _acte(person_id, id_fhir, visit_id):
    return {
        "procedure_occurrence_id": id_deterministe("procedure_occurrence", id_fhir),
        "person_id": person_id, "visit_occurrence_id": visit_id,
        "procedure_concept_id": 6, "procedure_datetime": "2026-01-10T09:20:00+01:00",
        "procedure_source_value": "http://snomed.info/sct|430193006",
    }


def _resultat(regions, ins, contenu=None) -> ResultatConversion:
    """Construit un ``ResultatConversion`` cohérent (person + lignes fournies)."""
    pseudo, person_id = _pseudo_et_id(ins)
    par_region = {}
    for region in regions:
        tables = {table: [] for table in TABLES}
        tables["person"].append(_ligne_person(person_id, pseudo))
        for table, lignes in (contenu or {}).get(region, {}).items():
            tables[table].extend(lignes)
        par_region[region] = tables
    return ResultatConversion(
        regions=tuple(regions), par_region=par_region, compteurs={},
        ecartees={}, non_chargees={}, anomalies=(),
    )


def _jeu(ins, regions=("region_rabat", "region_tanger")) -> ResultatConversion:
    """Dossier synthétique couvrant les tables, sur une ou deux régions.

    Les identifiants de ressource dérivent de ``ins`` : ``id_deterministe`` ne
    dépend PAS du patient, donc deux patients distincts ne doivent jamais
    partager le même id de ressource (comme dans le vrai DPI).
    """
    _, person_id = _pseudo_et_id(ins)
    cons_ref = f"cons-1-{ins}"
    cons = id_deterministe("visit_occurrence", cons_ref)
    contenu: dict = {}
    if "region_rabat" in regions:
        contenu["region_rabat"] = {
            "care_site": [_care_site("org-rab", "CHU-RAB-01")],
            "visit_occurrence": [_visite(person_id, cons_ref, 9202)],
            "condition_occurrence": [_condition(person_id, f"cond-1-{ins}", cons)],
            "measurement": [_mesure(person_id, f"obs-1-{ins}", cons)],
            "drug_exposure": [_medicament(person_id, f"pres-1-{ins}", cons)],
            "procedure_occurrence": [_acte(person_id, f"proc-1-{ins}", cons)],
        }
    if "region_tanger" in regions:
        contenu["region_tanger"] = {
            "care_site": [_care_site("org-tng", "HOP-TNG-01")],
            "visit_occurrence": [_visite(person_id, f"cons-2-{ins}", 9201),
                                 _visite(person_id, f"cons-3-{ins}", 9203)],
        }
    return _resultat(regions, ins, contenu)


def _compter(conn, region, table, colonne=None, valeur=None) -> int:
    requete = sql.SQL("SELECT count(*) FROM {}.{}").format(
        sql.Identifier(region), sql.Identifier(table))
    if colonne is not None:
        requete = requete + sql.SQL(" WHERE {} = %s").format(sql.Identifier(colonne))
    return conn.execute(requete, (valeur,) if colonne is not None else ()).fetchone()[0]


def _compter_personne(conn, region, pseudo) -> int:
    return _compter(conn, region, "person", "person_source_value", pseudo)


def _comptage_patient(conn, person_id) -> dict:
    """Nombre de lignes de chaque table portée par le patient, par région."""
    return {
        region: {table: _compter(conn, region, table, "person_id", person_id)
                 for table in TABLES_PATIENT}
        for region in REGIONS
    }


# ---------------------------------------------------------------------------
# Écriture conforme + idempotence
# ---------------------------------------------------------------------------
def test_ecriture_dossier_reel_conforme_a_attendu(schema):
    pseudo, person_id = _pseudo_et_id("INS-0000000001")
    with psycopg.connect(schema, autocommit=True) as conn:
        resultat = ecrire_conversion(conn, _resultat_reel(), pseudo)

    assert set(resultat.supprimes) == set(REGIONS)  # toutes les régions balayées
    assert resultat.supprimes["region_fes"]["person"] == 0
    assert resultat.inseres == ATTENDU

    with psycopg.connect(schema, autocommit=True) as conn:
        for region, attendu in ATTENDU.items():
            assert _compter_personne(conn, region, pseudo) == attendu["person"]
            for table in TABLES_PATIENT:
                assert _compter(conn, region, table, "person_id", person_id) == attendu[table]
        assert _compter_personne(conn, "region_fes", pseudo) == 0
        # aucun INS ni donnée nominative en base
        assert _compter(conn, "region_rabat", "person",
                        "person_source_value", "INS-0000000001") == 0
        assert pseudo.startswith("P-")


def test_idempotence_deux_puis_cinq_ecritures(schema):
    ins = "INS-IDEMPOTENT"
    pseudo, person_id = _pseudo_et_id(ins)
    resultat = _jeu(ins)
    with psycopg.connect(schema, autocommit=True) as conn:
        ecrire_conversion(conn, resultat, pseudo)
        ecrire_conversion(conn, resultat, pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        apres_deux = _comptage_patient(conn, person_id)
    with psycopg.connect(schema, autocommit=True) as conn:
        for _ in range(3):  # total 5 écritures
            ecrire_conversion(conn, resultat, pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        apres_cinq = _comptage_patient(conn, person_id)
    assert apres_deux == apres_cinq
    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo) == 1
        assert _compter_personne(conn, "region_tanger", pseudo) == 1


def test_remplacement_du_dossier_entier(schema):
    """Le dossier republié REMPLACE : une visite disparue n'est plus en base."""
    ins = "INS-REMPLACEMENT"
    pseudo, person_id = _pseudo_et_id(ins)
    nouveau = _resultat(("region_rabat",), ins, {"region_rabat": {
        "care_site": [_care_site("org-rab", "CHU-RAB-01")],
        "visit_occurrence": [_visite(person_id, f"cons-NOUVEAU-{ins}", 9201)],
    }})
    with psycopg.connect(schema, autocommit=True) as conn:
        ecrire_conversion(conn, _jeu(ins, ("region_rabat",)), pseudo)
        ecrire_conversion(conn, nouveau, pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        compte = _comptage_patient(conn, person_id)["region_rabat"]
        assert compte["visit_occurrence"] == 1
        assert compte["condition_occurrence"] == 0
        assert compte["drug_exposure"] == 0
        sources = conn.execute(
            sql.SQL("SELECT visit_source_value FROM {}.visit_occurrence WHERE person_id = %s")
            .format(sql.Identifier("region_rabat")), (person_id,)).fetchall()
        assert [s[0] for s in sources] == [f"cons-NOUVEAU-{ins}"]


def test_deplacement_de_region(schema):
    """Un patient ré-routé ailleurs : l'ancienne région est vidée."""
    ins = "INS-DEPLACEMENT"
    pseudo, person_id = _pseudo_et_id(ins)
    with psycopg.connect(schema, autocommit=True) as conn:
        ecrire_conversion(conn, _jeu(ins, ("region_rabat",)), pseudo)
        ecrire_conversion(conn, _jeu(ins, ("region_tanger",)), pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        compte = _comptage_patient(conn, person_id)
        assert _compter_personne(conn, "region_rabat", pseudo) == 0
        assert _compter_personne(conn, "region_tanger", pseudo) == 1
        assert compte["region_rabat"]["visit_occurrence"] == 0
        assert compte["region_tanger"]["visit_occurrence"] == 2


def test_isolation_deux_patients_et_care_site_partage(schema):
    ins1, ins2 = "INS-PAT-A", "INS-PAT-B"
    pseudo1, person_id1 = _pseudo_et_id(ins1)
    pseudo2, person_id2 = _pseudo_et_id(ins2)
    # Les deux patients partagent le MÊME care_site (même id d'organisation).
    commun = {"region_rabat": {"care_site": [_care_site("org-partage", "CHU-RAB-01")]}}
    jeu_b = _resultat(("region_rabat",), ins2, {
        "region_rabat": {"care_site": [_care_site("org-partage", "CHU-RAB-01")],
                         "visit_occurrence": [_visite(person_id2, f"cons-b-{ins2}", 9202)]}})
    with psycopg.connect(schema, autocommit=True) as conn:
        ecrire_conversion(conn, _resultat(("region_rabat",), ins1, commun), pseudo1)
        ecrire_conversion(conn, jeu_b, pseudo2)
        # réécriture de A ne doit pas toucher B, ni le care_site partagé
        ecrire_conversion(conn, _resultat(("region_rabat",), ins1, commun), pseudo1)
    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo1) == 1
        assert _compter_personne(conn, "region_rabat", pseudo2) == 1
        assert _compter(conn, "region_rabat", "visit_occurrence",
                        "person_id", person_id2) == 1  # celui de B intact
        assert _compter(conn, "region_rabat", "visit_occurrence",
                        "person_id", person_id1) == 0
        assert _compter(conn, "region_rabat", "care_site",
                        "care_site_id", id_deterministe("care_site", "org-partage")) == 1


def test_ancienne_route_person_bigserial_est_remplacee(schema):
    """Un dossier posé par l'ancienne route (person_id BIGSERIAL) est remplacé."""
    ins = "INS-ANCIENNE-ROUTE"
    pseudo, person_id = _pseudo_et_id(ins)
    with psycopg.connect(schema, autocommit=True) as conn:
        ancien = conn.execute(
            "INSERT INTO region_rabat.person "
            "(person_source_value, gender_concept_id, tranche_age) "
            "VALUES (%s, 8507, '30-34') RETURNING person_id", (pseudo,)).fetchone()[0]
        conn.execute(
            "INSERT INTO region_rabat.visit_occurrence "
            "(person_id, visit_concept_id, visit_source_value) VALUES (%s, 9202, 'ANCIEN')",
            (ancien,))
    with psycopg.connect(schema, autocommit=True) as conn:
        ecrire_conversion(conn, _jeu(ins), pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        lignes = conn.execute(
            sql.SQL("SELECT person_id FROM {}.person WHERE person_source_value = %s")
            .format(sql.Identifier("region_rabat")), (pseudo,)).fetchall()
        assert [ligne[0] for ligne in lignes] == [person_id]
        sources = conn.execute(
            sql.SQL("SELECT visit_source_value FROM {}.visit_occurrence WHERE person_id = %s")
            .format(sql.Identifier("region_rabat")), (person_id,)).fetchall()
        assert "ANCIEN" not in [s[0] for s in sources]


# ---------------------------------------------------------------------------
# Atomicité et rollback
# ---------------------------------------------------------------------------
def test_ligne_enfant_visite_absente_erreur_et_rollback_total(schema):
    ins = "INS-ENFANT-ORPHELIN"
    pseudo, person_id = _pseudo_et_id(ins)
    # condition pointant vers une visite absente du résultat (et absente en base)
    mauvais = _resultat(("region_rabat",), ins, {"region_rabat": {
        "condition_occurrence": [_condition(person_id, "cond-X", 987654321)]}})
    with psycopg.connect(schema, autocommit=True) as conn:
        with pytest.raises(ErreurEcriture):
            ecrire_conversion(conn, mauvais, pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo) == 0
        assert _compter(conn, "region_rabat", "condition_occurrence",
                        "person_id", person_id) == 0


def test_erreur_au_milieu_conserve_le_dossier_precedent(schema):
    """Une écriture en échec n'efface pas le dossier déjà présent (rollback)."""
    ins = "INS-ATOMIQUE"
    pseudo, person_id = _pseudo_et_id(ins)
    with psycopg.connect(schema, autocommit=True) as conn:
        ecrire_conversion(conn, _jeu(ins, ("region_rabat",)), pseudo)
    mauvais = _resultat(("region_rabat",), ins, {"region_rabat": {
        "condition_occurrence": [_condition(person_id, "cond-Y", 111222333)]}})
    with psycopg.connect(schema, autocommit=True) as conn:
        with pytest.raises(ErreurEcriture):
            ecrire_conversion(conn, mauvais, pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo) == 1
        compte = _comptage_patient(conn, person_id)["region_rabat"]
        assert compte["visit_occurrence"] == 1
        assert compte["condition_occurrence"] == 1


def test_aucune_region_base_inchangee(schema):
    """``aucune_region`` (trou de référentiel) : ni écriture ni suppression."""
    ins = "INS-AUCUNE-REGION"
    pseudo, person_id = _pseudo_et_id(ins)
    with psycopg.connect(schema, autocommit=True) as conn:
        ecrire_conversion(conn, _jeu(ins, ("region_rabat",)), pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        resultat = ecrire_conversion(conn, _resultat((), ins), pseudo)
    assert resultat.inseres == {}
    assert set(resultat.supprimes) == set(REGIONS)
    assert all(nb == 0 for c in resultat.supprimes.values() for nb in c.values())
    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo) == 1
        assert _comptage_patient(conn, person_id)["region_rabat"]["visit_occurrence"] == 1


# ---------------------------------------------------------------------------
# care_site : upsert sans écrasement par NULL
# ---------------------------------------------------------------------------
def test_care_site_nom_et_source_non_ecrases_par_null(schema):
    ins = "INS-CARE-SITE"
    pseudo, _ = _pseudo_et_id(ins)
    care_id = id_deterministe("care_site", "org-care")
    with psycopg.connect(schema, autocommit=True) as conn:
        conn.execute(
            "INSERT INTO region_rabat.care_site "
            "(care_site_id, care_site_name, care_site_source_value, care_site_source_id) "
            "VALUES (%s, %s, %s, %s)",
            (care_id, "Hôpital Existant", "ANCIEN", "ANCIEN-ID"))
        resultat = _resultat(("region_rabat",), ins, {"region_rabat": {
            "care_site": [{"care_site_id": care_id,
                           "care_site_source_value": None, "care_site_source_id": None}]}})
        ecrire_conversion(conn, resultat, pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        ligne = conn.execute(
            sql.SQL("SELECT care_site_name, care_site_source_value "
                    "FROM {}.care_site WHERE care_site_id = %s")
            .format(sql.Identifier("region_rabat")), (care_id,)).fetchone()
        assert ligne == ("Hôpital Existant", "ANCIEN")

    # Une valeur fournie, elle, remplace l'ancienne (COALESCE(EXCLUDED, existant)).
    with psycopg.connect(schema, autocommit=True) as conn:
        resultat = _resultat(("region_rabat",), ins, {"region_rabat": {
            "care_site": [{"care_site_id": care_id,
                           "care_site_source_value": "NOUVEAU", "care_site_source_id": None}]}})
        ecrire_conversion(conn, resultat, pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        ligne = conn.execute(
            sql.SQL("SELECT care_site_name, care_site_source_value "
                    "FROM {}.care_site WHERE care_site_id = %s")
            .format(sql.Identifier("region_rabat")), (care_id,)).fetchone()
        assert ligne == ("Hôpital Existant", "NOUVEAU")


# ---------------------------------------------------------------------------
# Garde-fous (échecs avant toute opération en base)
# ---------------------------------------------------------------------------
def test_region_hors_liste_refusee(schema):
    ins = "INS-REGION-INTERDITE"
    pseudo, _ = _pseudo_et_id(ins)
    with psycopg.connect(schema, autocommit=True) as conn:
        with pytest.raises(ErreurEcriture):
            ecrire_conversion(conn, _resultat(("region_xyz",), ins), pseudo)


def test_colonne_inconnue_refusee(schema):
    ins = "INS-COLONNE"
    pseudo, _ = _pseudo_et_id(ins)
    resultat = _resultat(("region_rabat",), ins)
    resultat.par_region["region_rabat"]["person"][0]["nom_patient"] = "Interdit"
    with psycopg.connect(schema, autocommit=True) as conn:
        with pytest.raises(ErreurEcriture):
            ecrire_conversion(conn, resultat, pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo) == 0


def test_pseudonyme_incoherent_ne_supprime_pas_un_autre_dossier(schema):
    ins_a, ins_b = "INS-PSEUDO-A", "INS-PSEUDO-B"
    pseudo_a, _ = _pseudo_et_id(ins_a)
    pseudo_b, _ = _pseudo_et_id(ins_b)
    with psycopg.connect(schema, autocommit=True) as conn:
        ecrire_conversion(conn, _jeu(ins_a, ("region_rabat",)), pseudo_a)
    with psycopg.connect(schema, autocommit=True) as conn:
        with pytest.raises(ErreurEcriture):
            # résultat de A présenté avec le pseudonyme de B
            ecrire_conversion(conn, _jeu(ins_a, ("region_rabat",)), pseudo_b)
    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo_a) == 1
        assert _compter_personne(conn, "region_rabat", pseudo_b) == 0


def test_ligne_enfant_sur_une_autre_personne_refusee(schema):
    ins = "INS-ENFANT-ETRANGER"
    pseudo, _ = _pseudo_et_id(ins)
    resultat = _resultat(("region_rabat",), ins, {"region_rabat": {
        "condition_occurrence": [_condition(424242, "cond-Z", None)]}})
    with psycopg.connect(schema, autocommit=True) as conn:
        with pytest.raises(ErreurEcriture):
            ecrire_conversion(conn, resultat, pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo) == 0


def test_message_erreur_sans_donnee(schema):
    ins = "INS-SANS-DONNEE"
    pseudo, person_id = _pseudo_et_id(ins)
    mauvais = _resultat(("region_rabat",), ins, {"region_rabat": {
        "condition_occurrence": [_condition(person_id, "cond-E", 555000111)]}})
    with psycopg.connect(schema, autocommit=True) as conn:
        with pytest.raises(ErreurEcriture) as info:
            ecrire_conversion(conn, mauvais, pseudo)
    texte = str(info.value)
    assert ins not in texte
    assert pseudo not in texte


# ---------------------------------------------------------------------------
# Transaction réelle en autocommit + concurrence
# ---------------------------------------------------------------------------
def test_transaction_reelle_sur_connexion_autocommit(schema):
    ins = "INS-AUTOCOMMIT"
    pseudo, person_id = _pseudo_et_id(ins)
    mauvais = _resultat(("region_rabat",), ins, {"region_rabat": {
        "condition_occurrence": [_condition(person_id, "cond-A", 777888999)]}})
    with psycopg.connect(schema, autocommit=True) as conn:
        with pytest.raises(ErreurEcriture):
            ecrire_conversion(conn, mauvais, pseudo)
    # rien n'a été validé malgré l'autocommit : la transaction a bien été annulée
    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo) == 0

    # et une écriture valide est bien persistée
    with psycopg.connect(schema, autocommit=True) as conn:
        ecrire_conversion(conn, _jeu(ins, ("region_rabat",)), pseudo)
    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo) == 1


def test_concurrence_deux_ecritures_meme_patient(schema):
    ins = "INS-CONCURRENCE"
    pseudo, person_id = _pseudo_et_id(ins)
    resultat = _jeu(ins)

    def _ecrire():
        with psycopg.connect(schema, autocommit=True) as conn:
            return ecrire_conversion(conn, resultat, pseudo)

    with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
        futurs = [pool.submit(_ecrire) for _ in range(2)]
        for futur in futurs:
            futur.result(timeout=30)  # pas de blocage : les deux finissent

    with psycopg.connect(schema, autocommit=True) as conn:
        assert _compter_personne(conn, "region_rabat", pseudo) == 1
        assert _compter_personne(conn, "region_tanger", pseudo) == 1
        compte = _comptage_patient(conn, person_id)
        assert compte["region_rabat"]["visit_occurrence"] == 1
        assert compte["region_tanger"]["visit_occurrence"] == 2


# ---------------------------------------------------------------------------
# Couverture de la suppression (clés étrangères) et colonnes
# ---------------------------------------------------------------------------
def test_toute_table_referencant_person_ou_visit_est_couverte(schema):
    """Vérifie via information_schema qu'aucune table ne référence person/
    visit_occurrence sans être couverte par la suppression (sinon on la signale)."""
    couvertes = set(ORDRE_SUPPRESSION) | {"person"}
    with psycopg.connect(schema, autocommit=True) as conn:
        for region in REGIONS:
            referencees = {
                ligne[0]
                for ligne in conn.execute(
                    """
                    SELECT DISTINCT tc.table_name
                    FROM information_schema.referential_constraints rc
                    JOIN information_schema.table_constraints tc
                      ON tc.constraint_name = rc.constraint_name
                     AND tc.constraint_schema = rc.constraint_schema
                    JOIN information_schema.constraint_column_usage ccu
                      ON ccu.constraint_name = rc.unique_constraint_name
                     AND ccu.constraint_schema = rc.unique_constraint_schema
                    WHERE tc.constraint_type = 'FOREIGN KEY'
                      AND tc.table_schema = %s
                      AND ccu.table_name IN ('person', 'visit_occurrence')
                    """,
                    (region,),
                ).fetchall()
            }
            non_couvertes = referencees - couvertes
            assert not non_couvertes, (
                f"{region} : tables référençant person/visit_occurrence et NON couvertes "
                f"par la suppression : {sorted(non_couvertes)}"
            )


def test_colonnes_ecrites_existent_au_schema(schema):
    """Les colonnes écrites existent réellement dans le schéma régional."""
    with psycopg.connect(schema, autocommit=True) as conn:
        for region in REGIONS:
            for table, colonnes in COLONNES.items():
                reelles = {
                    ligne[0]
                    for ligne in conn.execute(
                        "SELECT column_name FROM information_schema.columns "
                        "WHERE table_schema = %s AND table_name = %s",
                        (region, table),
                    ).fetchall()
                }
                assert set(colonnes) <= reelles, (region, table, set(colonnes) - reelles)
