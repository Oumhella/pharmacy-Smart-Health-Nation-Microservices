"""Tests de l'étape 3 : schéma ``vocab``, chargeur Athena, traduction des codes.

Isolation
---------
Les tests qui touchent PostgreSQL créent une base **JETABLE** dédiée
(``CREATE DATABASE hdh_vocab_test_<aléa>``) sur le serveur pointé par
``TEST_DATABASE_URL``, puis la suppriment (``DROP DATABASE``). La base de
développement partagée n'est donc jamais modifiée. Si le rôle n'a pas le droit
``CREATEDB``, ces tests sont ignorés (``pytest.skip``).

Licence
-------
Aucun fichier Athena réel n'est utilisé ni recopié : les tests créent leur propre
**jeu fictif** dont les ``concept_id`` (préfixe 991000xxx) sont volontairement
faux et ne proviennent d'aucun vocabulaire réel.

Les tests purs (normalisation de système, choix de coding, parité des marqueurs)
ne nécessitent aucune base.
"""

from __future__ import annotations

import datetime
import os
import pathlib
import re
import uuid

import psycopg
import pytest

from app.services import vocab
from scripts import charger_vocab

RACINE = pathlib.Path(__file__).resolve().parent.parent
SQL_SCHEMA = RACINE / "db" / "omop_schema.sql"
SQL_MIGRATION = RACINE / "db" / "migrations" / "003_vocab.sql"

TEST_DB = os.environ.get(
    "TEST_DATABASE_URL", "postgresql://hdh:change_me@localhost:5432/hdh"
)

TABLES_VOCAB = (
    "concept", "concept_relationship", "concept_ancestor",
    "vocabulary", "domain", "source_to_concept_map",
)


# ---------------------------------------------------------------------------
# Utilitaires SQL (identiques à tests/test_cible_dpi.py)
# ---------------------------------------------------------------------------
def _decouper_sql(sql: str) -> list[str]:
    """Découpe un script SQL en instructions (commentaires, chaînes, dollars)."""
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


# ---------------------------------------------------------------------------
# Base jetable (jamais la base partagée)
# ---------------------------------------------------------------------------
@pytest.fixture(scope="module")
def dsn_jetable() -> str:
    nom = "hdh_vocab_test_" + uuid.uuid4().hex[:10]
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


@pytest.fixture(scope="module")
def base_vocab(dsn_jetable: str) -> str:
    with psycopg.connect(dsn_jetable, autocommit=True) as c:
        _appliquer(c, SQL_SCHEMA)
    return dsn_jetable


@pytest.fixture
def env_vocab(base_vocab: str, monkeypatch) -> str:
    """Pointe DATABASE_URL sur la base jetable, tables vocab vidées."""
    monkeypatch.setenv("DATABASE_URL", base_vocab)
    with psycopg.connect(base_vocab, autocommit=True) as c:
        for t in TABLES_VOCAB:
            c.execute(f"TRUNCATE vocab.{t}")
    vocab.vider_cache()
    return base_vocab


@pytest.fixture(autouse=True)
def _vider_cache():
    vocab.vider_cache()
    yield
    vocab.vider_cache()


# ---------------------------------------------------------------------------
# Jeu fictif (aucune donnée Athena)
# ---------------------------------------------------------------------------
def _inserer_concept(c, concept_id, vocabulary_id, code, standard=None, invalid=None):
    c.execute(
        "INSERT INTO vocab.concept "
        "(concept_id, concept_name, domain_id, vocabulary_id, concept_class_id, "
        " standard_concept, concept_code, invalid_reason) "
        "VALUES (%s, 'Fictif', 'Fictif', %s, 'Fictif', %s, %s, %s)",
        (concept_id, vocabulary_id, standard, code, invalid),
    )


def _inserer_relation(c, c1, c2, relation, invalid=None):
    c.execute(
        "INSERT INTO vocab.concept_relationship "
        "(concept_id_1, concept_id_2, relationship_id, invalid_reason) "
        "VALUES (%s, %s, %s, %s)",
        (c1, c2, relation, invalid),
    )


# ---------------------------------------------------------------------------
# concept_id()
# ---------------------------------------------------------------------------
def test_concept_standard_sans_maps_to_retourne_son_id(env_vocab) -> None:
    with psycopg.connect(env_vocab, autocommit=True) as c:
        _inserer_concept(c, 991000001, "LOINC", "FAKE-LOINC-STD", standard="S")
    assert vocab.concept_id("FAKE-LOINC-STD", "http://loinc.org") == 991000001


def test_concept_non_standard_suit_maps_to(env_vocab) -> None:
    with psycopg.connect(env_vocab, autocommit=True) as c:
        _inserer_concept(c, 991000002, "ICD10", "FAKE-ICD-1")
        _inserer_concept(c, 991000003, "SNOMED", "FAKE-SNOMED-1", standard="S")
        _inserer_relation(c, 991000002, 991000003, "Maps to")
    assert vocab.concept_id("FAKE-ICD-1", "http://hl7.org/fhir/sid/icd-10") == 991000003


def test_plusieurs_cibles_non_atc_choisit_la_plus_petite(env_vocab) -> None:
    # Non-ATC (ICD10) : plusieurs cibles => la plus petite concept_id.
    with psycopg.connect(env_vocab, autocommit=True) as c:
        _inserer_concept(c, 991000010, "ICD10", "FAKE-ICD-2")
        _inserer_concept(c, 991000011, "SNOMED", "FAKE-SNOMED-2", standard="S")
        _inserer_concept(c, 991000020, "SNOMED", "FAKE-SNOMED-3", standard="S")
        _inserer_relation(c, 991000010, 991000020, "Maps to")
        _inserer_relation(c, 991000010, 991000011, "Maps to")
    assert vocab.concept_id("FAKE-ICD-2", "http://hl7.org/fhir/sid/icd-10") == 991000011


def test_atc_mono_cible_retourne_la_cible(env_vocab) -> None:
    # ATC : une seule cible => cette cible.
    with psycopg.connect(env_vocab, autocommit=True) as c:
        _inserer_concept(c, 991000070, "ATC", "FAKE-ATC-MONO")
        _inserer_concept(c, 991000071, "RxNorm", "FAKE-RX-MONO", standard="S")
        _inserer_relation(c, 991000070, 991000071, "Maps to")
    assert vocab.concept_id("FAKE-ATC-MONO", "http://www.whocc.no/atc") == 991000071


def test_atc_multi_cibles_retourne_zero(env_vocab) -> None:
    # ATC : code d'association (plusieurs cibles) => 0, jamais une seule cible.
    with psycopg.connect(env_vocab, autocommit=True) as c:
        _inserer_concept(c, 991000080, "ATC", "FAKE-ATC-MULTI")
        _inserer_concept(c, 991000081, "RxNorm", "FAKE-RX-1", standard="S")
        _inserer_concept(c, 991000082, "RxNorm", "FAKE-RX-2", standard="S")
        _inserer_relation(c, 991000080, 991000081, "Maps to")
        _inserer_relation(c, 991000080, 991000082, "Maps to")
    assert vocab.concept_id("FAKE-ATC-MULTI", "http://www.whocc.no/atc") == 0


def test_atc_sans_cible_retourne_zero(env_vocab) -> None:
    with psycopg.connect(env_vocab, autocommit=True) as c:
        _inserer_concept(c, 991000090, "ATC", "FAKE-ATC-SEUL")
    assert vocab.concept_id("FAKE-ATC-SEUL", "http://www.whocc.no/atc") == 0


def test_code_inconnu_retourne_zero(env_vocab) -> None:
    assert vocab.concept_id("FAKE-INCONNU", "http://loinc.org") == 0


def test_systeme_inconnu_retourne_zero(env_vocab) -> None:
    assert vocab.concept_id("4548-4", "http://exemple.invalid/systeme") == 0


def test_vocab_vide_repli_dictionnaire(env_vocab) -> None:
    # vocab.concept est vide : repli sur mapping_codes.py (utilisé tel quel)
    assert vocab.concept_id("4548-4", "http://loinc.org") == 3004410
    assert vocab.concept_id("389221", "http://www.nlm.nih.gov/research/umls/rxnorm") == 1518254


def test_relation_invalidee_ignoree(env_vocab) -> None:
    with psycopg.connect(env_vocab, autocommit=True) as c:
        _inserer_concept(c, 991000030, "ICD10", "FAKE-ICD-3")
        _inserer_concept(c, 991000031, "SNOMED", "FAKE-SNOMED-4", standard="S")
        _inserer_relation(c, 991000030, 991000031, "Maps to", invalid="D")
    # relation invalidée => non suivie ; origine non standard => repli => 0
    assert vocab.concept_id("FAKE-ICD-3", "http://hl7.org/fhir/sid/icd-10") == 0


def test_concept_invalide_ignore(env_vocab) -> None:
    with psycopg.connect(env_vocab, autocommit=True) as c:
        _inserer_concept(c, 991000040, "LOINC", "FAKE-BAD", invalid="D")
    assert vocab.concept_id("FAKE-BAD", "http://loinc.org") == 0


def test_systeme_normalise(env_vocab) -> None:
    with psycopg.connect(env_vocab, autocommit=True) as c:
        _inserer_concept(c, 991000050, "LOINC", "FAKE-NORM", standard="S")
    assert vocab.concept_id("FAKE-NORM", " HTTP://LOINC.ORG/ ") == 991000050
    assert vocab.normaliser_systeme("http://snomed.info/sct/") == "SNOMED"
    assert vocab.normaliser_systeme(" HTTP://LOINC.ORG ") == "LOINC"
    assert vocab.normaliser_systeme("http://exemple.invalid") is None


def test_relation_configurable_pour_atc(env_vocab) -> None:
    """La relation suivie est un réglage : ATC via une relation dédiée."""
    with psycopg.connect(env_vocab, autocommit=True) as c:
        _inserer_concept(c, 991000060, "ATC", "FAKE-ATC-1")
        _inserer_concept(c, 991000061, "RxNorm", "FAKE-RXNORM-1", standard="S")
        _inserer_relation(c, 991000060, 991000061, "REL-ATC-FICTIVE")
    # sans relation : ATC non standard, pas de Maps to => 0
    assert vocab.concept_id("FAKE-ATC-1", "http://www.whocc.no/atc") == 0
    # avec la relation passée en paramètre => cible standard
    assert vocab.concept_id(
        "FAKE-ATC-1", "http://www.whocc.no/atc", relation="REL-ATC-FICTIVE"
    ) == 991000061


# ---------------------------------------------------------------------------
# choisir_coding()
# ---------------------------------------------------------------------------
def test_choisir_coding_par_systeme() -> None:
    codings = [
        {"system": "http://hl7.org/fhir/sid/icd-10", "code": "E11"},
        {"system": "http://snomed.info/sct", "code": "44054006"},
    ]
    choisi = vocab.choisir_coding(codings, ["http://snomed.info/sct"])
    assert choisi == codings[1]


def test_choisir_coding_aucun_systeme_prefere_present() -> None:
    codings = [{"system": "http://exemple.invalid", "code": "X"}]
    assert vocab.choisir_coding(codings, ["http://snomed.info/sct"]) is None
    assert vocab.choisir_coding([], ["http://snomed.info/sct"]) is None


# ---------------------------------------------------------------------------
# Chargeur Athena
# ---------------------------------------------------------------------------
def _ecrire_jeu_fictif(dossier: pathlib.Path) -> pathlib.Path:
    dossier.mkdir(parents=True, exist_ok=True)
    (dossier / "CONCEPT.csv").write_text(
        "concept_id\tconcept_name\tdomain_id\tvocabulary_id\tconcept_class_id"
        "\tstandard_concept\tconcept_code\tvalid_start_date\tvalid_end_date\tinvalid_reason\n"
        '991000001\tLibellé "fictif" 1\tFictif\tLOINC\tFictif\tS\tFAKE-L1\t19700101\t20991231\t\n'
        '991000002\tLibellé "fictif" 2\tFictif\tATC\tFictif\t\tFAKE-A1\t19700101\t20991231\t\n'
        '991000003\tLibellé "fictif" 3\tFictif\tRxNorm\tFictif\tS\tFAKE-R1\t19700101\t20991231\t\n',
        encoding="utf-8",
    )
    (dossier / "CONCEPT_RELATIONSHIP.csv").write_text(
        "concept_id_1\tconcept_id_2\trelationship_id\tvalid_start_date\tvalid_end_date\tinvalid_reason\n"
        "991000002\t991000003\tMaps to\t19700101\t20991231\t\n"
        "991000002\t991000001\tAutre relation\t19700101\t20991231\t\n"
        "991000002\t991000003\tMaps to\t19700101\t20991231\t\n",
        encoding="utf-8",
    )
    return dossier


def test_chargeur_filtre_relations_et_rejouable(env_vocab, tmp_path) -> None:
    dossier = _ecrire_jeu_fictif(tmp_path / "athena")

    c1 = charger_vocab.charger(dossier, env_vocab, {"Maps to"}, log=lambda *_: None)
    assert c1["concept"] == 3
    assert c1["concept_relationship"] == 2  # seules les lignes "Maps to"
    assert c1["vocabulary"] is None  # fichier absent, ignoré
    assert c1["domain"] is None

    # les guillemets des libellés sont littéraux et les dates YYYYMMDD chargées
    with psycopg.connect(env_vocab, autocommit=True) as c:
        nom, debut = c.execute(
            "SELECT concept_name, valid_start_date FROM vocab.concept "
            "WHERE concept_id = 991000001"
        ).fetchone()
        assert nom == 'Libellé "fictif" 1'
        assert debut == datetime.date(1970, 1, 1)

    # rejouer ne duplique rien
    c2 = charger_vocab.charger(dossier, env_vocab, {"Maps to"}, log=lambda *_: None)
    assert c2 == c1
    with psycopg.connect(env_vocab, autocommit=True) as c:
        assert c.execute("SELECT count(*) FROM vocab.concept_relationship").fetchone()[0] == 2

    # autre liste de relations : le filtre change bien
    c3 = charger_vocab.charger(dossier, env_vocab, {"Autre relation"}, log=lambda *_: None)
    assert c3["concept_relationship"] == 1
    with psycopg.connect(env_vocab, autocommit=True) as c:
        rel = c.execute("SELECT relationship_id FROM vocab.concept_relationship").fetchall()
        assert rel == [("Autre relation",)]


def test_chargeur_fichiers_absents_ignores(env_vocab, tmp_path) -> None:
    vide = tmp_path / "vide"
    vide.mkdir()
    comptes = charger_vocab.charger(vide, env_vocab, {"Maps to"}, log=lambda *_: None)
    assert comptes["concept"] is None
    assert comptes["concept_relationship"] is None


# ---------------------------------------------------------------------------
# Parité du bloc dupliqué + migration idempotente
# ---------------------------------------------------------------------------
def _bloc_vocab(chemin: pathlib.Path) -> str:
    texte = chemin.read_text(encoding="utf-8")
    m = re.search(r"(?m)^-- BEGIN VOCAB[ \t]*$(.*?)^-- END VOCAB[ \t]*$", texte, re.S)
    assert m, f"marqueurs VOCAB absents dans {chemin}"
    return m.group(1).strip()


def test_bloc_vocab_identique_dans_les_deux_fichiers() -> None:
    assert _bloc_vocab(SQL_SCHEMA) == _bloc_vocab(SQL_MIGRATION)


def test_migration_vocab_idempotente(dsn_jetable: str) -> None:
    with psycopg.connect(dsn_jetable, autocommit=True) as c:
        _appliquer(c, SQL_SCHEMA)
        _appliquer(c, SQL_MIGRATION)
        _appliquer(c, SQL_MIGRATION)
        for t in TABLES_VOCAB:
            assert _table_existe(c, "vocab", t), t
