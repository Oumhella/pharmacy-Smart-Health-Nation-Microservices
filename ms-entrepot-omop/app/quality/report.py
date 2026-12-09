from datetime import datetime, timezone

import psycopg
from psycopg import sql

from app.config import REGIONS
from app.database import get_connection
from app.quality.rules import RULES

_FAMILY_BY_RULE = {rule["name"]: rule["family"] for rule in RULES}


def build_report(conn, regions=None, date_lot: datetime | None = None):
    """Calculé à chaque appel. Une ligne par région et par règle."""
    lot_dt = (date_lot or datetime.now(timezone.utc)).astimezone(timezone.utc)
    date_iso = lot_dt.isoformat()
    results = []
    for region in (regions or REGIONS):
        for rule in RULES:
            entry = {
                "region": region,
                "family": rule["family"],
                "rule": rule["name"],
                "table": rule["table"],
                "date": date_iso,
            }
            try:
                total, defects = rule["fn"](conn, region)
                est_bloquant = bool(rule.get("bloquant", False)) and defects > 0
                entry.update(total=total, defects=defects, bloquant=est_bloquant)
            except psycopg.errors.UndefinedTable:
                entry.update(total=None, defects=None, bloquant=False, error="table absente")
            results.append(entry)
    return results


def enregistrer_rapports(regions=None, conn=None, schema_admin="admin"):
    """Calcule les rapports de qualité et les enregistre en une transaction dans admin.rapport_qualite."""
    def _run(c):
        date_lot = datetime.now(timezone.utc)
        results = build_report(c, regions, date_lot=date_lot)
        insert_sql = sql.SQL(
            "INSERT INTO {tbl} (date, region, table_cible, regle, nb_lignes, nb_anomalies, bloquant) "
            "VALUES (%s, %s, %s, %s, %s, %s, %s)"
        ).format(tbl=sql.Identifier(schema_admin, "rapport_qualite"))
        with c.transaction():
            with c.cursor() as cur:
                for entry in results:
                    if entry.get("total") is None:
                        continue
                    cur.execute(
                        insert_sql,
                        (
                            date_lot,
                            entry["region"],
                            entry["table"],
                            entry["rule"],
                            entry["total"],
                            entry["defects"],
                            entry["bloquant"],
                        ),
                    )
        return results

    if conn is not None:
        return _run(conn)
    with get_connection() as c:
        return _run(c)


def lire_derniers_rapports(conn, regions=None, schema_admin="admin"):
    """Lit les rapports du dernier lot enregistré dans admin.rapport_qualite."""
    tbl = sql.Identifier(schema_admin, "rapport_qualite")
    if regions:
        query = sql.SQL(
            "SELECT date, region, table_cible, regle, nb_lignes, nb_anomalies, bloquant "
            "FROM {tbl} "
            "WHERE date = (SELECT MAX(date) FROM {tbl}) AND region = ANY(%s) "
            "ORDER BY id"
        ).format(tbl=tbl)
        params = [list(regions)]
    else:
        query = sql.SQL(
            "SELECT date, region, table_cible, regle, nb_lignes, nb_anomalies, bloquant "
            "FROM {tbl} "
            "WHERE date = (SELECT MAX(date) FROM {tbl}) "
            "ORDER BY id"
        ).format(tbl=tbl)
        params = None

    with conn.cursor() as cur:
        cur.execute(query, params)
        rows = cur.fetchall()

    return [
        {
            "region": region,
            "family": _FAMILY_BY_RULE.get(regle),
            "rule": regle,
            "table": table_cible,
            "total": nb_lignes,
            "defects": nb_anomalies,
            "date": dt.astimezone(timezone.utc).isoformat() if isinstance(dt, datetime) else str(dt),
            "bloquant": bool(bloquant),
        }
        for dt, region, table_cible, regle, nb_lignes, nb_anomalies, bloquant in rows
    ]
