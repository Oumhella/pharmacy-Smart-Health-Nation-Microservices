"""
Service de collecte des statistiques des microservices vers dwh.* et admin.journal_collecte.
"""

from __future__ import annotations

import json
import logging
import threading
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import httpx
from psycopg import sql
from psycopg.types.json import Jsonb

from app.config import (
    SERVICE_DIR,
    get_collecte_taille_max_octets,
    get_collecte_timeout_connexion_s,
    get_collecte_timeout_lecture_s,
    get_hub_client_id,
    get_hub_client_secret,
    get_hub_token_url,
    get_sources_stats,
    get_stats_scope,
)
from app.database import get_collecte_connection

logger = logging.getLogger(__name__)

_MARGE_EXPIRATION_S = 30.0
collecte_lock = threading.Lock()
_cache_jeton: dict[str, Any] = {
    "cle_cache": None,
    "jeton": None,
    "expire_a": 0.0,
}


class EnveloppeInvalide(ValueError):
    """Erreur de validation d'une enveloppe statistique."""


class ReponseTropGrande(Exception):
    """Erreur levée lorsqu'une réponse dépasse la taille maximale autorisée."""


def vider_cache_jeton() -> None:
    """Réinitialise le cache du jeton OAuth2 (utile pour les tests)."""
    _cache_jeton["cle_cache"] = None
    _cache_jeton["jeton"] = None
    _cache_jeton["expire_a"] = 0.0


def _timeout_httpx() -> httpx.Timeout:
    return httpx.Timeout(
        connect=get_collecte_timeout_connexion_s(),
        read=get_collecte_timeout_lecture_s(),
        write=get_collecte_timeout_connexion_s(),
        pool=get_collecte_timeout_connexion_s(),
    )


def obtenir_jeton(transport: httpx.BaseTransport | None = None) -> str:
    """Obtient un jeton client_credentials auprès de G1 avec mise en cache."""
    token_url = get_hub_token_url()
    client_id = get_hub_client_id()
    client_secret = get_hub_client_secret()
    scope = get_stats_scope()
    cle_cache = (token_url, client_id, scope)

    maintenant = time.monotonic()
    if (
        _cache_jeton["jeton"] is not None
        and _cache_jeton["cle_cache"] == cle_cache
        and maintenant < (_cache_jeton["expire_a"] - _MARGE_EXPIRATION_S)
    ):
        return _cache_jeton["jeton"]

    with httpx.Client(timeout=_timeout_httpx(), transport=transport) as client:
        resp = client.post(
            token_url,
            auth=(client_id, client_secret),
            data={"grant_type": "client_credentials", "scope": scope},
        )
        resp.raise_for_status()
        payload = resp.json()

    jeton = payload.get("access_token")
    if not jeton or not isinstance(jeton, str):
        raise RuntimeError("Réponse OAuth2 invalide : access_token manquant.")

    expires_in = float(payload.get("expires_in", 300))
    _cache_jeton["cle_cache"] = cle_cache
    _cache_jeton["jeton"] = jeton
    _cache_jeton["expire_a"] = time.monotonic() + expires_in
    return jeton


def _resoudre_chemin_fichier(url: str) -> Path:
    brut = url[len("file:"):]
    if brut.startswith("//"):
        brut = brut[2:]
    chemin = Path(brut)
    if not chemin.is_absolute() and not chemin.exists():
        chemin_service = SERVICE_DIR / chemin
        if chemin_service.exists():
            return chemin_service
    return chemin


def lire_source(
    nom: str,
    url: str,
    transport: httpx.BaseTransport | None = None,
) -> Any:
    """Lit l'enveloppe JSON d'une source locale (file:) ou HTTP(S) avec limite de taille."""
    taille_max = get_collecte_taille_max_octets()

    if url.startswith("file:"):
        chemin = _resoudre_chemin_fichier(url)
        if not chemin.exists():
            raise FileNotFoundError(f"Fichier source introuvable pour {nom} : {chemin}")
        if chemin.stat().st_size > taille_max:
            raise ReponseTropGrande(
                f"La réponse de {nom} dépasse la taille maximale ({taille_max} octets)."
            )
        return json.loads(chemin.read_text(encoding="utf-8"))

    jeton = obtenir_jeton(transport=transport)
    headers = {"Authorization": f"Bearer {jeton}", "Accept": "application/json"}

    with httpx.Client(timeout=_timeout_httpx(), transport=transport) as client:
        with client.stream("GET", url, headers=headers) as resp:
            resp.raise_for_status()
            content_length = resp.headers.get("Content-Length")
            if content_length is not None and int(content_length) > taille_max:
                raise ReponseTropGrande(
                    f"La réponse de {nom} dépasse la taille maximale ({taille_max} octets)."
                )
            morceaux: list[bytes] = []
            total = 0
            for chunk in resp.iter_bytes():
                total += len(chunk)
                if total > taille_max:
                    raise ReponseTropGrande(
                        f"La réponse de {nom} dépasse la taille maximale ({taille_max} octets)."
                    )
                morceaux.append(chunk)

    return json.loads(b"".join(morceaux).decode("utf-8"))


def valider_enveloppe(donnees: Any, nom_attendu: str | None = None) -> dict[str, Any]:
    """Valide la structure d'une enveloppe statistique et l'unicité des codes."""
    if not isinstance(donnees, dict):
        raise EnveloppeInvalide("L'enveloppe doit être un objet JSON.")

    source = donnees.get("source")
    if not isinstance(source, str) or not source.strip():
        raise EnveloppeInvalide("Champ obligatoire 'source' absent ou vide.")
    if nom_attendu is not None and source != nom_attendu:
        raise EnveloppeInvalide(
            f"Le champ 'source' ({source}) ne correspond pas à la source configurée ({nom_attendu})."
        )

    genere_le = donnees.get("genere_le")
    if not isinstance(genere_le, str) or not genere_le.strip():
        raise EnveloppeInvalide("Champ obligatoire 'genere_le' absent ou vide.")
    try:
        datetime.fromisoformat(genere_le)
    except ValueError as exc:
        raise EnveloppeInvalide(f"Format de date 'genere_le' invalide (ISO 8601 attendu) : {genere_le}") from exc

    elements = donnees.get("elements")
    if not isinstance(elements, list):
        raise EnveloppeInvalide("Champ obligatoire 'elements' absent ou non liste.")

    codes_vus: set[str] = set()
    for idx, el in enumerate(elements):
        if not isinstance(el, dict):
            raise EnveloppeInvalide(f"Élément #{idx} invalide : objet JSON attendu.")
        code = el.get("code")
        if not isinstance(code, str) or not code.strip():
            raise EnveloppeInvalide(f"Élément #{idx} : champ 'code' obligatoire absent ou vide.")
        if code in codes_vus:
            raise EnveloppeInvalide(f"Code dupliqué dans 'elements' : {code}")
        codes_vus.add(code)

        libelle = el.get("libelle")
        if not isinstance(libelle, str) or not libelle.strip():
            raise EnveloppeInvalide(f"Élément '{code}' : champ 'libelle' obligatoire absent ou vide.")

        if "donnees" not in el or el["donnees"] is None:
            raise EnveloppeInvalide(f"Élément '{code}' : champ 'donnees' obligatoire absent.")

        affichage = el.get("affichage")
        if affichage is not None and not isinstance(affichage, str):
            raise EnveloppeInvalide(f"Élément '{code}' : 'affichage' doit être une chaîne.")

    return donnees


def _ecrire_journal(
    conn,
    schema_admin: str,
    collecte_le: datetime,
    source: str,
    statut: str,
    nb_elements: int | None,
    duree_ms: int,
    erreur: str | None,
) -> None:
    q = sql.SQL(
        "INSERT INTO {tbl} (collecte_le, source, statut, nb_elements, duree_ms, erreur) "
        "VALUES (%s, %s, %s, %s, %s, %s)"
    ).format(tbl=sql.Identifier(schema_admin, "journal_collecte"))
    with conn.cursor() as cur:
        cur.execute(q, (collecte_le, source, statut, nb_elements, duree_ms, erreur))


def _enregistrer_succes(
    conn,
    schema_dwh: str,
    schema_admin: str,
    nom: str,
    elements: list[dict[str, Any]],
    collecte_le: datetime,
    duree_ms: int,
) -> None:
    upsert_cat = sql.SQL(
        "INSERT INTO {tbl} (source, code, libelle, affichage) "
        "VALUES (%s, %s, %s, %s) "
        "ON CONFLICT (source, code) DO UPDATE SET "
        "libelle = EXCLUDED.libelle, affichage = EXCLUDED.affichage"
    ).format(tbl=sql.Identifier(schema_dwh, "element_catalogue"))

    insert_fait = sql.SQL(
        "INSERT INTO {tbl} (source, code, donnees, collecte_le) "
        "VALUES (%s, %s, %s, %s)"
    ).format(tbl=sql.Identifier(schema_dwh, "fait_element"))

    with conn.transaction():
        with conn.cursor() as cur:
            for el in elements:
                cur.execute(upsert_cat, (nom, el["code"], el["libelle"], el.get("affichage")))
                cur.execute(insert_fait, (nom, el["code"], Jsonb(el["donnees"]), collecte_le))
        _ecrire_journal(conn, schema_admin, collecte_le, nom, "ok", len(elements), duree_ms, None)


def _enregistrer_echec_ou_rejet(
    conn,
    schema_admin: str,
    collecte_le: datetime,
    nom: str,
    statut: str,
    duree_ms: int,
    erreur: str,
) -> None:
    with conn.transaction():
        _ecrire_journal(conn, schema_admin, collecte_le, nom, statut, None, duree_ms, erreur)


def collecter_source(
    nom: str,
    url: str,
    conn=None,
    schema_dwh: str = "dwh",
    schema_admin: str = "admin",
    transport: httpx.BaseTransport | None = None,
) -> dict[str, Any]:
    """Collecte une source statistique, persiste catalogue/faits/journal et capture toute erreur."""
    debut = time.monotonic()
    collecte_le = datetime.now(timezone.utc)
    statut = "echec"
    nb_elements: int | None = None
    erreur: str | None = None

    try:
        donnees = lire_source(nom, url, transport=transport)
        enveloppe = valider_enveloppe(donnees, nom_attendu=nom)
        elements = enveloppe["elements"]
        duree_ms = int((time.monotonic() - debut) * 1000)

        if conn is not None:
            _enregistrer_succes(conn, schema_dwh, schema_admin, nom, elements, collecte_le, duree_ms)
        else:
            with get_collecte_connection() as c:
                _enregistrer_succes(c, schema_dwh, schema_admin, nom, elements, collecte_le, duree_ms)

        statut = "ok"
        nb_elements = len(elements)
    except EnveloppeInvalide as exc:
        duree_ms = int((time.monotonic() - debut) * 1000)
        statut = "rejete"
        erreur = str(exc)
        logger.warning("Enveloppe rejetée pour la source %s : %s", nom, erreur)
        try:
            if conn is not None:
                _enregistrer_echec_ou_rejet(conn, schema_admin, collecte_le, nom, statut, duree_ms, erreur)
            else:
                with get_collecte_connection() as c:
                    _enregistrer_echec_ou_rejet(c, schema_admin, collecte_le, nom, statut, duree_ms, erreur)
        except Exception:
            logger.exception("Impossible d'écrire le journal de rejet pour %s.", nom)
    except Exception as exc:
        duree_ms = int((time.monotonic() - debut) * 1000)
        statut = "echec"
        erreur = str(exc)
        logger.warning("Échec de collecte pour la source %s : %s", nom, erreur)
        try:
            if conn is not None:
                _enregistrer_echec_ou_rejet(conn, schema_admin, collecte_le, nom, statut, duree_ms, erreur)
            else:
                with get_collecte_connection() as c:
                    _enregistrer_echec_ou_rejet(c, schema_admin, collecte_le, nom, statut, duree_ms, erreur)
        except Exception:
            logger.exception("Impossible d'écrire le journal d'échec pour %s.", nom)

    return {
        "source": nom,
        "statut": statut,
        "nb_elements": nb_elements,
        "duree_ms": duree_ms,
        "erreur": erreur,
    }


def collecter_toutes(
    conn=None,
    schema_dwh: str = "dwh",
    schema_admin: str = "admin",
    transport: httpx.BaseTransport | None = None,
) -> dict[str, dict[str, Any]]:
    """Collecte toutes les sources configurées indépendamment et retourne le résumé."""
    sources = get_sources_stats()
    resultats: dict[str, dict[str, Any]] = {}
    for nom, url in sources.items():
        resultats[nom] = collecter_source(
            nom,
            url,
            conn=conn,
            schema_dwh=schema_dwh,
            schema_admin=schema_admin,
            transport=transport,
        )
    return resultats
