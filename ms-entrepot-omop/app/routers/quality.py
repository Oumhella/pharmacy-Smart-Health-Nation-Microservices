from fastapi import APIRouter, Depends, HTTPException

from app.config import REGIONS, get_role_supervision
from app.database import get_read_connection
from app.quality.report import enregistrer_rapports, lire_derniers_rapports
from app.quality.stats import build_stats
from app.security.jwt_auth import require_role

router = APIRouter(tags=["quality"])

@router.get(
    "/quality/reports",
    dependencies=[Depends(require_role(get_role_supervision))],
)
def quality_reports(region: str | None = None, recalculer: bool = False):
    if region is not None and region not in REGIONS:
        raise HTTPException(status_code=404, detail="Région inconnue")

    if recalculer:
        rapports = enregistrer_rapports()
        return [r for r in rapports if r["region"] == region] if region else rapports

    with get_read_connection() as conn:
        rapports = lire_derniers_rapports(conn, [region] if region else None)

    if not rapports:
        rapports = enregistrer_rapports()
        return [r for r in rapports if r["region"] == region] if region else rapports

    return rapports


@router.get(
    "/stats",
    dependencies=[Depends(require_role(get_role_supervision))],
)
def stats():
    with get_read_connection() as conn:
        return build_stats(conn)
