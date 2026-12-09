"""
Route POST /ingest/fhir

Couche d'adaptation HTTP entre FastAPI et le pipeline centralisé d'ingestion
``app.services.traiter_bundle.traiter_bundle`` (étape 5B). Le routeur ne réalise
AUCUNE opération métier : il ouvre une connexion en ``autocommit=True``, délègue
le traitement au service, puis traduit le résultat (ou l'exception) en réponse
HTTP.

Règles de sécurité :
- Le corps du Bundle n'est ni journalisé ni renvoyé.
- L'INS, le pseudonyme, le contenu médical, les identifiants internes
  (``person_id``, ``journal_id``) et les détails d'exception ne sont JAMAIS exposés.
- Les réponses d'erreur sont génériques et ne contiennent aucune donnée sensible.
"""

from __future__ import annotations

import logging
from typing import Any

from fastapi import APIRouter, Body, Depends, HTTPException
from pydantic import BaseModel

from app.config import get_ingest_scope
from app.database import get_ingest_connection
from app.quality.report import enregistrer_rapports
from app.security.jwt_auth import require_scope
from app.services.traiter_bundle import (
    STATUT_ACCEPTE,
    STATUT_SANS_REGION,
    ErreurJournal,
    ErreurTraitement,
    ResultatTraitement,
    traiter_bundle,
)

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/ingest", tags=["ingest"])


# ---------------------------------------------------------------------------
# Modèle de réponse
# ---------------------------------------------------------------------------

class IngestResponse(BaseModel):
    """Réponse d'ingestion : jamais de donnée patient ni d'identifiant interne."""

    statut: str
    regions: list[str]
    inseres: dict[str, dict[str, int]]
    supprimes: dict[str, dict[str, int]]
    nb_anomalies: int


# ---------------------------------------------------------------------------
# Mapping UNIQUE résultat/exception -> HTTP
# ---------------------------------------------------------------------------

# Détails génériques (jamais de texte d'exception, jamais de donnée patient).
_DETAIL_REJET: dict[int, str] = {
    400: "Bundle illisible.",
    422: "Bundle inutilisable.",
}
_DETAIL_REJET_DEFAUT = "Bundle inutilisable."
_DETAIL_ERREUR = "Erreur interne lors du traitement du Bundle."

# Statuts sans écriture de données considérés comme un succès HTTP (200).
_STATUTS_SUCCES = frozenset({STATUT_ACCEPTE, STATUT_SANS_REGION})


def _adapter_resultat(resultat: ResultatTraitement) -> IngestResponse:
    """
    Traduit un ``ResultatTraitement`` en réponse HTTP (point de mapping unique).

    - ``accepte`` / ``sans_region`` -> 200 (corps ``IngestResponse``) ;
    - ``rejete`` -> HTTPException avec le ``code_http`` décidé par le service
      (400 si illisible, 422 si inutilisable).
    """
    if resultat.statut in _STATUTS_SUCCES:
        return IngestResponse(
            statut=resultat.statut,
            regions=list(resultat.regions),
            inseres=resultat.inseres,
            supprimes=resultat.supprimes,
            nb_anomalies=resultat.nb_anomalies,
        )
    raise HTTPException(
        status_code=resultat.code_http,
        detail=_DETAIL_REJET.get(resultat.code_http, _DETAIL_REJET_DEFAUT),
    )


# ---------------------------------------------------------------------------
# Route principale
# ---------------------------------------------------------------------------

@router.post(
    "/fhir",
    response_model=IngestResponse,
    status_code=200,
    dependencies=[Depends(require_scope(get_ingest_scope))],
)
def ingest_fhir(bundle: Any = Body(...)) -> IngestResponse:
    """
    Reçoit un Bundle FHIR R4, le traite via ``traiter_bundle`` et renvoie le statut.

    Le corps est accepté tel quel (``Any``) afin que la classification
    « illisible » (400) / « inutilisable » (422) soit faite par le service et non
    par la validation Pydantic.

    Mapping :
    - ``accepte`` / ``sans_region`` -> 200 (statut explicite dans le corps) ;
    - ``rejete`` -> 400 (illisible) ou 422 (inutilisable) ;
    - ``ErreurTraitement`` / ``ErreurJournal`` / ``ValueError`` -> 500 ;
    - toute autre exception imprévue -> 500.
    """
    try:
        with get_ingest_connection() as conn:
            resultat = traiter_bundle(bundle, conn, source="http")
    except (ErreurTraitement, ErreurJournal, ValueError) as exc:
        # Journalisation SANS texte d'exception (nom de classe uniquement).
        logger.error("Échec du traitement du Bundle HTTP (%s).", type(exc).__name__)
        raise HTTPException(status_code=500, detail=_DETAIL_ERREUR) from exc
    except Exception as exc:  # erreur imprévue : 500 générique, aucune fuite
        logger.error("Erreur imprévue lors du traitement du Bundle HTTP (%s).", type(exc).__name__)
        raise HTTPException(status_code=500, detail=_DETAIL_ERREUR) from exc

    # Rapports de qualité : uniquement après une ingestion réellement acceptée.
    if resultat.statut == STATUT_ACCEPTE:
        try:
            enregistrer_rapports()
        except Exception as exc:
            logger.error("Échec de l'enregistrement des rapports qualité (%s).", type(exc).__name__)

    return _adapter_resultat(resultat)
