"""
Tests du service de collecte (app/services/collecte.py) sans réseau ni DB externe.
"""

from __future__ import annotations

import json
from contextlib import contextmanager

import httpx
import pytest

from app.services.collecte import (
    collecter_source,
    collecter_toutes,
    obtenir_jeton,
    vider_cache_jeton,
)


class FakeCursor:
    def __init__(self, db: FakeDB):
        self.db = db

    def __enter__(self):
        return self

    def __exit__(self, exc_type, exc, tb):
        return False

    def execute(self, query, params=None):
        q_str = str(query)
        if "element_catalogue" in q_str:
            source, code, libelle, affichage = params
            self.db.catalogue[(source, code)] = {
                "source": source,
                "code": code,
                "libelle": libelle,
                "affichage": affichage,
            }
        elif "fait_element" in q_str:
            source, code, donnees, collecte_le = params
            self.db.faits.append(
                {
                    "source": source,
                    "code": code,
                    "donnees": donnees.obj if hasattr(donnees, "obj") else donnees,
                    "collecte_le": collecte_le,
                }
            )
        elif "journal_collecte" in q_str:
            collecte_le, source, statut, nb_elements, duree_ms, erreur = params
            self.db.journal.append(
                {
                    "collecte_le": collecte_le,
                    "source": source,
                    "statut": statut,
                    "nb_elements": nb_elements,
                    "duree_ms": duree_ms,
                    "erreur": erreur,
                }
            )


class FakeDB:
    def __init__(self):
        self.catalogue: dict[tuple[str, str], dict] = {}
        self.faits: list[dict] = []
        self.journal: list[dict] = []

    @contextmanager
    def transaction(self):
        cat_snap = dict(self.catalogue)
        faits_snap = list(self.faits)
        journal_snap = list(self.journal)
        try:
            yield
        except Exception:
            self.catalogue = cat_snap
            self.faits = faits_snap
            self.journal = journal_snap
            raise

    def cursor(self):
        return FakeCursor(self)


@pytest.fixture(autouse=True)
def nettoyer_cache():
    vider_cache_jeton()
    yield
    vider_cache_jeton()


def test_enveloppe_valide_enregistre_faits_et_journal_ok():
    db = FakeDB()
    resume = collecter_source("dpi", "file:data/mocks/dpi.json", conn=db)

    assert resume["statut"] == "ok"
    assert resume["nb_elements"] == 3
    assert len(db.catalogue) == 3
    assert len(db.faits) == 3
    assert len(db.journal) == 1
    assert db.journal[0]["statut"] == "ok"
    assert db.journal[0]["nb_elements"] == 3


def test_enveloppe_invalide_rejete_sans_aucun_fait(tmp_path):
    fichier = tmp_path / "bad.json"
    fichier.write_text(
        json.dumps({"source": "autre_source", "genere_le": "2026-12-04T10:00:00Z", "elements": []}),
        encoding="utf-8",
    )
    db = FakeDB()
    resume = collecter_source("dpi", f"file:{fichier}", conn=db)

    assert resume["statut"] == "rejete"
    assert resume["erreur"] is not None
    assert len(db.catalogue) == 0
    assert len(db.faits) == 0
    assert len(db.journal) == 1
    assert db.journal[0]["statut"] == "rejete"


def test_source_en_erreur_donne_echec_et_autres_continuent(monkeypatch):
    monkeypatch.setenv(
        "SOURCES_STATS",
        "inexistante=file:data/mocks/introuvable.json,dpi=file:data/mocks/dpi.json",
    )
    db = FakeDB()
    resumes = collecter_toutes(conn=db)

    assert resumes["inexistante"]["statut"] == "echec"
    assert resumes["dpi"]["statut"] == "ok"
    assert len(db.faits) == 3
    assert [j["statut"] for j in db.journal] == ["echec", "ok"]


def test_deux_collectes_de_suite_conservent_deux_series():
    db = FakeDB()
    r1 = collecter_source("dpi", "file:data/mocks/dpi.json", conn=db)
    r2 = collecter_source("dpi", "file:data/mocks/dpi.json", conn=db)

    assert r1["statut"] == "ok"
    assert r2["statut"] == "ok"
    assert len(db.catalogue) == 3
    assert len(db.faits) == 6
    assert len(db.journal) == 2
    assert len({f["collecte_le"] for f in db.faits}) == 2


def test_reponse_plus_de_1_mo_refusee(monkeypatch):
    monkeypatch.setenv("HUB_TOKEN_URL", "https://auth.local/oauth2/token")
    monkeypatch.setenv("HUB_CLIENT_ID", "ms-entrepot-omop")
    monkeypatch.setenv("HUB_CLIENT_SECRET", "secret-test")
    monkeypatch.setenv("COLLECTE_TAILLE_MAX_OCTETS", "1048576")

    gros_corps = b"{" + b" " * (1048576 + 100) + b"}"

    def handler(request: httpx.Request) -> httpx.Response:
        if str(request.url) == "https://auth.local/oauth2/token":
            return httpx.Response(200, json={"access_token": "tok-123", "expires_in": 300})
        return httpx.Response(200, content=gros_corps)

    transport = httpx.MockTransport(handler)
    db = FakeDB()
    resume = collecter_source("dpi", "https://dpi.local/stats", conn=db, transport=transport)

    assert resume["statut"] == "echec"
    assert "taille maximale" in (resume["erreur"] or "")
    assert len(db.faits) == 0
    assert len(db.journal) == 1
    assert db.journal[0]["statut"] == "echec"


def test_obtenir_jeton_cache_et_basic_auth(monkeypatch):
    monkeypatch.setenv("HUB_TOKEN_URL", "https://auth.local/oauth2/token")
    monkeypatch.setenv("HUB_CLIENT_ID", "client-g3")
    monkeypatch.setenv("HUB_CLIENT_SECRET", "secret-g3")
    appels = 0

    def handler(request: httpx.Request) -> httpx.Response:
        nonlocal appels
        appels += 1
        assert request.headers["Authorization"].startswith("Basic ")
        return httpx.Response(200, json={"access_token": "tok-cache", "expires_in": 300})

    transport = httpx.MockTransport(handler)
    t1 = obtenir_jeton(transport=transport)
    t2 = obtenir_jeton(transport=transport)
    assert t1 == "tok-cache"
    assert t2 == "tok-cache"
    assert appels == 1


def test_planificateur_demarre_et_sarrete_sans_erreur(monkeypatch):
    from fastapi.testclient import TestClient
    from app.main import app

    monkeypatch.setenv("SOURCES_STATS", "dpi=file:data/mocks/dpi.json")
    monkeypatch.setenv("COLLECTE_INTERVALLE_MIN", "15")

    with TestClient(app) as client:
        assert app.state.scheduler is not None
        assert app.state.scheduler.running is True
        job = app.state.scheduler.get_job("collecte_periodique")
        assert job is not None
        assert job.max_instances == 1
        assert job.coalesce is True
        assert client.get("/health").status_code == 200

    assert app.state.scheduler.running is False


def test_planificateur_ignore_si_sources_stats_vide(monkeypatch):
    from fastapi.testclient import TestClient
    from app.main import app

    monkeypatch.delenv("SOURCES_STATS", raising=False)
    with TestClient(app) as client:
        assert app.state.scheduler is None
        assert client.get("/health").status_code == 200


def test_collecte_en_exception_narrete_pas_application(monkeypatch):
    from fastapi.testclient import TestClient
    import app.main as main_mod

    monkeypatch.setenv("SOURCES_STATS", "dpi=file:data/mocks/dpi.json")

    def boom():
        raise RuntimeError("Erreur simulée")

    monkeypatch.setattr(main_mod, "collecter_toutes", boom)

    with TestClient(main_mod.app) as client:
        # Ne doit lever aucune exception
        main_mod._executer_collecte_securisee()
        assert main_mod.app.state.scheduler.running is True
        assert client.get("/health").status_code == 200
