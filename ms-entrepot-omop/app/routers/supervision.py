"""
Routes de supervision DWH (/supervision/*).
"""

from __future__ import annotations

import logging
from datetime import datetime
from typing import Any

from fastapi import APIRouter, Depends, HTTPException, Query
from starlette.concurrency import run_in_threadpool

from app.config import get_role_supervision
from app.database import get_read_connection
from app.security.jwt_auth import require_role
from app.services.collecte import collecte_lock, collecter_toutes
from app.services.journal_supervision import journaliser_appel

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/supervision", tags=["supervision"])
_exiger_supervision = require_role(get_role_supervision)


def _statuts_sources(conn) -> dict[str, str]:
    """Retourne {source: 'joignable' | 'indisponible'} depuis la dernière collecte de chaque source."""
    with conn.cursor() as cur:
        cur.execute(
            "SELECT DISTINCT ON (source) source, statut "
            "FROM admin.journal_collecte "
            "ORDER BY source, collecte_le DESC, id DESC"
        )
        rows = cur.fetchall()
    return {
        src: ("joignable" if st == "ok" else "indisponible")
        for src, st in rows
    }


def _parse_iso_datetime(val: str | None, nom_param: str) -> datetime | None:
    if val is None:
        return None
    try:
        return datetime.fromisoformat(val)
    except ValueError as exc:
        raise HTTPException(
            status_code=422,
            detail=f"Paramètre '{nom_param}' invalide (ISO 8601 attendu) : {val}",
        ) from exc


@router.get("/sources")
def lister_sources(claims: dict[str, Any] = Depends(_exiger_supervision)) -> list[dict[str, Any]]:
    """Retourne l'état de chaque source présente dans admin.journal_collecte."""
    client_sub = str(claims.get("sub") or "inconnu")
    try:
        with get_read_connection() as conn:
            with conn.cursor() as cur:
                cur.execute(
                    "SELECT DISTINCT ON (source) source, statut, collecte_le "
                    "FROM admin.journal_collecte "
                    "ORDER BY source, collecte_le DESC, id DESC"
                )
                dernieres = cur.fetchall()

                cur.execute(
                    "SELECT DISTINCT ON (source) source, erreur, collecte_le "
                    "FROM admin.journal_collecte "
                    "WHERE erreur IS NOT NULL "
                    "ORDER BY source, collecte_le DESC, id DESC"
                )
                erreurs = {src: {"erreur": err, "date": dt} for src, err, dt in cur.fetchall()}

                cur.execute(
                    "SELECT DISTINCT ON (source) source, nb_elements "
                    "FROM admin.journal_collecte "
                    "WHERE statut = 'ok' "
                    "ORDER BY source, collecte_le DESC, id DESC"
                )
                nb_ok = {src: nb for src, nb in cur.fetchall()}

        resultat = [
            {
                "source": src,
                "statut": "joignable" if st == "ok" else "indisponible",
                "derniere_collecte": dt,
                "derniere_erreur": erreurs.get(src),
                "nb_elements": nb_ok.get(src),
            }
            for src, st, dt in dernieres
        ]
    finally:
        journaliser_appel(client_sub, "/supervision/sources")

    return resultat


@router.get("/indicateurs")
def lister_indicateurs(
    source: str | None = None,
    code: str | None = None,
    claims: dict[str, Any] = Depends(_exiger_supervision),
) -> list[dict[str, Any]]:
    """Retourne la dernière valeur de chaque élément de dwh.fait_element, groupée par source."""
    client_sub = str(claims.get("sub") or "inconnu")
    try:
        with get_read_connection() as conn:
            statuts = _statuts_sources(conn)
            with conn.cursor() as cur:
                cur.execute(
                    "SELECT DISTINCT ON (f.source, f.code) "
                    "       f.source, f.code, c.libelle, c.affichage, f.donnees, f.collecte_le "
                    "FROM dwh.fait_element f "
                    "LEFT JOIN dwh.element_catalogue c "
                    "       ON c.source = f.source AND c.code = f.code "
                    "WHERE (%s::text IS NULL OR f.source = %s) "
                    "  AND (%s::text IS NULL OR f.code = %s) "
                    "ORDER BY f.source, f.code, f.collecte_le DESC, f.id DESC",
                    (source, source, code, code),
                )
                rows = cur.fetchall()

        groupes: dict[str, dict[str, Any]] = {}
        for src, cd, libelle, affichage, donnees, collecte_le in rows:
            if src not in groupes:
                groupes[src] = {
                    "source": src,
                    "statut": statuts.get(src, "indisponible"),
                    "collecte_le": collecte_le,
                    "elements": [],
                }
            elif collecte_le is not None and (
                groupes[src]["collecte_le"] is None or collecte_le > groupes[src]["collecte_le"]
            ):
                groupes[src]["collecte_le"] = collecte_le

            groupes[src]["elements"].append(
                {
                    "code": cd,
                    "libelle": libelle,
                    "affichage": affichage,
                    "donnees": donnees,
                }
            )
    finally:
        journaliser_appel(client_sub, "/supervision/indicateurs", source=source)

    return list(groupes.values())


@router.get("/historique")
def lire_historique(
    source: str = Query(..., min_length=1),
    code: str = Query(..., min_length=1),
    du: str | None = None,
    au: str | None = None,
    limite: int = Query(default=1000, ge=1, le=1000),
    claims: dict[str, Any] = Depends(_exiger_supervision),
) -> dict[str, Any]:
    """Retourne la série temporelle (max 1000 points) d'un indicateur donné."""
    client_sub = str(claims.get("sub") or "inconnu")
    du_dt = _parse_iso_datetime(du, "du")
    au_dt = _parse_iso_datetime(au, "au")

    try:
        with get_read_connection() as conn:
            with conn.cursor() as cur:
                cur.execute(
                    "SELECT libelle, affichage FROM dwh.element_catalogue "
                    "WHERE source = %s AND code = %s",
                    (source, code),
                )
                cat = cur.fetchone()
                if cat is None:
                    raise HTTPException(status_code=404, detail="Couple source/code inconnu")
                libelle, affichage = cat

                cur.execute(
                    "SELECT collecte_le, donnees "
                    "FROM dwh.fait_element "
                    "WHERE source = %s AND code = %s "
                    "  AND (%s::timestamptz IS NULL OR collecte_le >= %s) "
                    "  AND (%s::timestamptz IS NULL OR collecte_le <= %s) "
                    "ORDER BY collecte_le ASC, id ASC "
                    "LIMIT %s",
                    (source, code, du_dt, du_dt, au_dt, au_dt, limite),
                )
                points = [
                    {"collecte_le": collecte_le, "donnees": donnees}
                    for collecte_le, donnees in cur.fetchall()
                ]
    finally:
        journaliser_appel(client_sub, "/supervision/historique", source=source)

    return {
        "source": source,
        "code": code,
        "libelle": libelle,
        "affichage": affichage,
        "points": points,
    }


@router.post("/collecte")
async def declencher_collecte(claims: dict[str, Any] = Depends(_exiger_supervision)) -> dict[str, Any]:
    """Déclenche manuellement collecter_toutes() si aucune collecte n'est en cours."""
    client_sub = str(claims.get("sub") or "inconnu")
    if not collecte_lock.acquire(blocking=False):
        journaliser_appel(client_sub, "/supervision/collecte")
        raise HTTPException(status_code=409, detail="Une collecte est déjà en cours.")

    try:
        resume = await run_in_threadpool(collecter_toutes)
    finally:
        collecte_lock.release()
        journaliser_appel(client_sub, "/supervision/collecte")

    return resume
