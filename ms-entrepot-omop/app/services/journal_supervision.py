"""
Journalisation des appels de supervision dans admin.journal_supervision.
"""

from __future__ import annotations

import logging

from app.database import get_connection

logger = logging.getLogger(__name__)


def journaliser_appel(
    client_sub: str | None,
    route: str,
    source: str | None = None,
) -> None:
    """Insère un appel dans admin.journal_supervision sans jamais lever d'exception."""
    try:
        with get_connection() as conn:
            with conn.transaction():
                with conn.cursor() as cur:
                    cur.execute(
                        "INSERT INTO admin.journal_supervision (client_sub, route, source) "
                        "VALUES (%s, %s, %s)",
                        (client_sub, route, source),
                    )
    except Exception as exc:
        logger.warning(
            "Échec de journalisation dans admin.journal_supervision (%s): %s",
            route,
            exc,
        )
