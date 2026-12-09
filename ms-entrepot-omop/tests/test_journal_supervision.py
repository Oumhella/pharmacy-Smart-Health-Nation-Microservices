"""
Tests du service de journalisation des appels de supervision.
"""

from __future__ import annotations

import logging
from contextlib import contextmanager

import app.services.journal_supervision as journal_mod
from app.services.journal_supervision import journaliser_appel


def test_journaliser_appel_ecrit_ligne_avec_champs(monkeypatch):
    appels = []

    class FakeCursor:
        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        def execute(self, query, params=None):
            appels.append((query, params))

    class FakeConn:
        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        @contextmanager
        def transaction(self):
            yield

        def cursor(self):
            return FakeCursor()

    monkeypatch.setattr(journal_mod, "get_connection", lambda: FakeConn())

    journaliser_appel("super-admin-1", "/supervision/indicateurs", source="dpi")

    assert len(appels) == 1
    query, params = appels[0]
    assert "INSERT INTO admin.journal_supervision" in query
    assert params == ("super-admin-1", "/supervision/indicateurs", "dpi")


def test_journaliser_appel_source_facultative(monkeypatch):
    appels = []

    class FakeCursor:
        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        def execute(self, query, params=None):
            appels.append(params)

    class FakeConn:
        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        @contextmanager
        def transaction(self):
            yield

        def cursor(self):
            return FakeCursor()

    monkeypatch.setattr(journal_mod, "get_connection", lambda: FakeConn())

    journaliser_appel("super-admin-1", "/supervision/sources")

    assert appels == [("super-admin-1", "/supervision/sources", None)]


def test_journaliser_appel_erreur_ne_leve_pas_exception(monkeypatch, caplog):
    def boom():
        raise RuntimeError("DB indisponible")

    monkeypatch.setattr(journal_mod, "get_connection", boom)

    with caplog.at_level(logging.WARNING):
        journaliser_appel("super-admin-1", "/supervision/sources")

    assert "Échec de journalisation" in caplog.text
