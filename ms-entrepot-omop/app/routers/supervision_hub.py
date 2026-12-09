"""
Routeur du Hub Analytics — ``GET /supervision/hub`` (étape 7, sous-étape 4).

Expose les indicateurs agrégés des six vues ``analytics.*`` (migration
``004_analytics.sql``) au dashboard de supervision.

Routeur **indépendant** : ``app/routers/supervision.py`` (Membre 3) n'est pas
modifié. L'ajout de la ligne ``include_router`` dans ``app/main.py`` relève d'une
sous-étape ultérieure.

Confidentialité (règles impératives)
------------------------------------
- Un **seul niveau géographique** par réponse : ``region`` fournie -> cette région
  seule ; ``region`` absente -> niveau **national** (``region IS NULL``). Jamais les
  deux simultanément (anti-soustraction national/régional).
- Les masquages SQL (``analytics.masquer_effectif``, seuil de 5 patients) sont
  laissés **tels quels** : aucune valeur ``NULL`` n'est recalculée ni contournée.
- Aucune donnée individuelle (``person_id``, INS, pseudonyme, identifiant FHIR)
  n'est jamais exposée ; les erreurs sont génériques (aucune requête SQL, chaîne de
  connexion ni détail PostgreSQL).

Périmètre temporel (``du`` / ``au``)
------------------------------------
- Appliqué à ``v_ingestion_par_jour`` et ``v_anomalies_resume`` (colonne ``jour``).
- **Non** appliqué à ``v_patients_par_region``, ``v_prevalence_par_pathologie`` et
  ``v_hba1c_par_region`` : ces vues reflètent l'**état courant** de l'entrepôt et
  ne portent pas de colonne de date (signalé dans l'élément ``hub_avertissements``).

Contrat de sortie (enveloppe de statistiques)
---------------------------------------------
``GET /supervision/hub`` est une **source de statistiques** aspirée par le
collecteur ``app/services/collecte.py`` (Membre 3), **pas** un endpoint du
frontend. Il renvoie donc exactement une **enveloppe** acceptée par
``valider_enveloppe()`` : ``{"source": "hub", "genere_le": <ISO 8601>,
"elements": [{"code", "libelle", "affichage"?, "donnees"}]}``. Les champs
``statut`` et ``collecte_le`` relèvent de la collecte (Membre 3) et ne sont
**jamais** produits ici.
"""

from __future__ import annotations

import logging
from datetime import date, datetime, timedelta, timezone
from typing import Any

from fastapi import APIRouter, Depends, HTTPException

from app.config import REGIONS, get_role_supervision
from app.database import get_read_connection
from app.security.jwt_auth import require_role
from app.services.journal_supervision import journaliser_appel

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/supervision", tags=["supervision-hub"])

# Même garde que les autres routes de supervision (dépendances publiques
# réutilisées : aucun deuxième mécanisme JWT, fichier Membre 3 non modifié).
_exiger_supervision = require_role(get_role_supervision)

_ROUTE = "/supervision/hub"

_DETAIL_PARAM_INVALIDE = "Paramètre invalide."
_DETAIL_ERREUR = "Erreur interne lors de la lecture des indicateurs du Hub."

MESSAGE_OPPOSITIONS = (
    "Indicateur non disponible : aucune source de données exploitable."
)
AVERTISSEMENT_ETAT_COURANT = (
    "Les indicateurs de prévalence et HbA1c reflètent l'état courant de l'entrepôt "
    "et ne sont pas filtrés historiquement par 'du'/'au'."
)


# ---------------------------------------------------------------------------
# Requêtes (lecture seule ; schéma `analytics` en dur, aucun identifiant interpolé)
# ---------------------------------------------------------------------------

_SQL_INGESTION_PAR_JOUR = """
    SELECT jour, source, statut, nb_dossiers
    FROM analytics.v_ingestion_par_jour
    WHERE (%(du)s::date IS NULL OR jour >= %(du)s::date)
      AND (%(au)s::date IS NULL OR jour <= %(au)s::date)
    ORDER BY jour, source, statut
"""

_SQL_INGESTION_SYNTHESE = """
    SELECT source, recus, acceptes, sans_region, rejetes, erreurs, patients_distincts
    FROM analytics.v_ingestion_synthese
    ORDER BY source
"""

# Un seul niveau : `region` NULL -> ligne nationale ; sinon la région seule.
_SQL_PATIENTS_PAR_REGION = """
    SELECT region, nb_patients
    FROM analytics.v_patients_par_region
    WHERE region IS NOT DISTINCT FROM %(region)s::text
"""

_SQL_PREVALENCE = """
    SELECT region, condition_concept_id, condition_source_value, nb_patients
    FROM analytics.v_prevalence_par_pathologie
    WHERE region IS NOT DISTINCT FROM %(region)s::text
    ORDER BY nb_patients DESC NULLS LAST, condition_concept_id
"""

_SQL_HBA1C = """
    SELECT region, nb_mesures, nb_patients, valeur_moyenne, valeur_mediane, mesures_hors_plage
    FROM analytics.v_hba1c_par_region
    WHERE region IS NOT DISTINCT FROM %(region)s::text
"""

_SQL_ANOMALIES = """
    SELECT jour, source, type_ressource, motif, nb
    FROM analytics.v_anomalies_resume
    WHERE (%(du)s::date IS NULL OR jour >= %(du)s::date)
      AND (%(au)s::date IS NULL OR jour <= %(au)s::date)
    ORDER BY jour, source, type_ressource, motif
"""


# ---------------------------------------------------------------------------
# Validation des paramètres
# ---------------------------------------------------------------------------

def _valider_region(region: str | None) -> str | None:
    """Retourne la région validée (ou None pour le niveau national). 422 si inconnue."""
    if region is None or region == "":
        return None
    if region not in REGIONS:
        raise HTTPException(status_code=422, detail=_DETAIL_PARAM_INVALIDE)
    return region


def _parse_date_iso(val: str | None, nom_param: str) -> date | None:
    """Convertit une date ISO ``YYYY-MM-DD`` ; 422 si le format est invalide."""
    if val is None or val == "":
        return None
    try:
        return datetime.strptime(val, "%Y-%m-%d").date()
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=_DETAIL_PARAM_INVALIDE) from exc


# ---------------------------------------------------------------------------
# Lecture des indicateurs
# ---------------------------------------------------------------------------

def _recuperer_indicateurs(
    conn, region: str | None, du: date | None, au: date | None
) -> dict[str, list[dict[str, Any]]]:
    """Exécute les six requêtes et renvoie les indicateurs bruts (aucune agrégation Python)."""
    params = {"region": region, "du": du, "au": au}

    with conn.cursor() as cur:
        cur.execute(_SQL_INGESTION_PAR_JOUR, params)
        par_jour = [
            {"jour": jour, "source": source, "statut": statut, "nb_dossiers": nb}
            for jour, source, statut, nb in cur.fetchall()
        ]

        cur.execute(_SQL_INGESTION_SYNTHESE)
        synthese = [
            {
                "source": source,
                "recus": recus,
                "acceptes": acceptes,
                "sans_region": sans_region,
                "rejetes": rejetes,
                "erreurs": erreurs,
                "patients_distincts": patients_distincts,
            }
            for source, recus, acceptes, sans_region, rejetes, erreurs, patients_distincts
            in cur.fetchall()
        ]

        cur.execute(_SQL_PATIENTS_PAR_REGION, params)
        patients_par_region = [
            {"region": rg, "nb_patients": nb} for rg, nb in cur.fetchall()
        ]

        cur.execute(_SQL_PREVALENCE, params)
        prevalence = [
            {
                "region": rg,
                "condition_concept_id": concept_id,
                "condition_source_value": source_value,
                "nb_patients": nb,
            }
            for rg, concept_id, source_value, nb in cur.fetchall()
        ]

        cur.execute(_SQL_HBA1C, params)
        hba1c = [
            {
                "region": rg,
                "nb_mesures": nb_mesures,
                "nb_patients": nb_patients,
                "valeur_moyenne": valeur_moyenne,
                "valeur_mediane": valeur_mediane,
                "mesures_hors_plage": mesures_hors_plage,
            }
            for rg, nb_mesures, nb_patients, valeur_moyenne, valeur_mediane, mesures_hors_plage
            in cur.fetchall()
        ]

        cur.execute(_SQL_ANOMALIES, params)
        anomalies = [
            {
                "jour": jour,
                "source": source,
                "type_ressource": type_ressource,
                "motif": motif,
                "nb": nb,
            }
            for jour, source, type_ressource, motif, nb in cur.fetchall()
        ]

    return {
        "par_jour": par_jour,
        "synthese": synthese,
        "patients_par_region": patients_par_region,
        "prevalence": prevalence,
        "hba1c": hba1c,
        "anomalies": anomalies,
    }


# ---------------------------------------------------------------------------
# Adaptateur de sortie : enveloppe de statistiques (contrat du collecteur Membre 3)
# ---------------------------------------------------------------------------
# Les codes sont stables et uniques ; les ``libelle`` sont toujours non vides
# (exigence de ``valider_enveloppe``). Les éléments ``tableau`` conservent les
# valeurs ``NULL`` de masquage : rien n'est recalculé ni contourné.

_SOURCE_HUB = "hub"

CODE_INGESTION_PAR_JOUR = "hub_ingestion_par_jour"
CODE_INGESTION_SYNTHESE = "hub_ingestion_synthese"
CODE_PATIENTS_PAR_REGION = "hub_patients_par_region"
CODE_PREVALENCE = "hub_prevalence_par_pathologie"
CODE_HBA1C = "hub_hba1c_par_region"
CODE_ANOMALIES = "hub_anomalies"
CODE_AVERTISSEMENTS = "hub_avertissements"
CODE_OPPOSITIONS = "hub_oppositions"


def _iso(val: object) -> str | None:
    """Sérialise une ``date``/``datetime`` en ISO ; laisse passer ``None`` et ``str``."""
    if val is None:
        return None
    if isinstance(val, date):  # datetime est une sous-classe de date
        return val.isoformat()
    return str(val)


def _element_ingestion_par_jour(
    par_jour: list[dict[str, Any]], du: date | None, au: date | None
) -> dict[str, Any]:
    """Courbe : un point par jour, une série par source (somme des statuts)."""
    points: dict[str, dict[str, Any]] = {}
    for ligne in par_jour:
        jour_iso = _iso(ligne["jour"])
        point = points.setdefault(jour_iso, {"jour": jour_iso})
        source = ligne["source"]
        point[source] = int(point.get(source, 0)) + (ligne["nb_dossiers"] or 0)
    return {
        "code": CODE_INGESTION_PAR_JOUR,
        "libelle": "Ingestion par jour",
        "affichage": "courbe",
        "donnees": {
            "points": [points[jour] for jour in sorted(points)],
            "unite": "dossiers",
            "periode": {
                "debut_inclus": _iso(du),
                "fin_exclue": _iso(au + timedelta(days=1)) if au is not None else None,
            },
        },
    }


def _element_ingestion_synthese(synthese: list[dict[str, Any]]) -> dict[str, Any]:
    colonnes = [
        "source", "recus", "acceptes", "sans_region",
        "rejetes", "erreurs", "patients_distincts",
    ]
    lignes = [
        [
            r["source"], r["recus"], r["acceptes"], r["sans_region"],
            r["rejetes"], r["erreurs"], r["patients_distincts"],
        ]
        for r in synthese
    ]
    return {
        "code": CODE_INGESTION_SYNTHESE,
        "libelle": "Synthèse des ingestions",
        "affichage": "tableau",
        "donnees": {"colonnes": colonnes, "lignes": lignes},
    }


def _element_patients_par_region(patients: list[dict[str, Any]]) -> dict[str, Any]:
    return {
        "code": CODE_PATIENTS_PAR_REGION,
        "libelle": "Patients par région",
        "affichage": "tableau",
        "donnees": {
            "colonnes": ["region", "nb_patients"],
            "lignes": [[r["region"], r["nb_patients"]] for r in patients],
        },
    }


def _element_prevalence(prevalence: list[dict[str, Any]]) -> dict[str, Any]:
    return {
        "code": CODE_PREVALENCE,
        "libelle": "Prévalence par pathologie",
        "affichage": "tableau",
        "donnees": {
            "colonnes": ["concept_id", "code_source", "nb_patients"],
            "lignes": [
                [r["condition_concept_id"], r["condition_source_value"], r["nb_patients"]]
                for r in prevalence
            ],
        },
    }


def _element_hba1c(hba1c: list[dict[str, Any]]) -> dict[str, Any]:
    colonnes = [
        "region", "nb_mesures", "nb_patients",
        "valeur_moyenne", "valeur_mediane", "mesures_hors_plage",
    ]
    lignes = [
        [
            r["region"], r["nb_mesures"], r["nb_patients"],
            r["valeur_moyenne"], r["valeur_mediane"], r["mesures_hors_plage"],
        ]
        for r in hba1c
    ]
    return {
        "code": CODE_HBA1C,
        "libelle": "HbA1c par région",
        "affichage": "tableau",
        "donnees": {"colonnes": colonnes, "lignes": lignes},
    }


def _element_anomalies(anomalies: list[dict[str, Any]]) -> dict[str, Any]:
    colonnes = ["jour", "source", "type_ressource", "motif", "nb"]
    lignes = [
        [_iso(r["jour"]), r["source"], r["type_ressource"], r["motif"], r["nb"]]
        for r in anomalies
    ]
    return {
        "code": CODE_ANOMALIES,
        "libelle": "Anomalies de routage",
        "affichage": "tableau",
        "donnees": {"colonnes": colonnes, "lignes": lignes},
    }


def _element_texte(code: str, libelle: str, texte: str) -> dict[str, Any]:
    return {
        "code": code,
        "libelle": libelle,
        "affichage": "texte",
        "donnees": {"texte": texte},
    }


def _adapter_enveloppe(
    donnees: dict[str, list[dict[str, Any]]], du: date | None, au: date | None
) -> dict[str, Any]:
    """Transforme les indicateurs bruts en enveloppe ``{source, genere_le, elements}``."""
    elements = [
        _element_ingestion_par_jour(donnees["par_jour"], du, au),
        _element_ingestion_synthese(donnees["synthese"]),
        _element_patients_par_region(donnees["patients_par_region"]),
        _element_prevalence(donnees["prevalence"]),
        _element_hba1c(donnees["hba1c"]),
        _element_anomalies(donnees["anomalies"]),
        _element_texte(CODE_AVERTISSEMENTS, "Avertissements", AVERTISSEMENT_ETAT_COURANT),
        _element_texte(CODE_OPPOSITIONS, "Oppositions", MESSAGE_OPPOSITIONS),
    ]
    return {
        "source": _SOURCE_HUB,
        "genere_le": datetime.now(timezone.utc).isoformat(),
        "elements": elements,
    }


# ---------------------------------------------------------------------------
# Endpoint
# ---------------------------------------------------------------------------

@router.get("/hub")
def lire_hub(
    region: str | None = None,
    du: str | None = None,
    au: str | None = None,
    claims: dict[str, Any] = Depends(_exiger_supervision),
) -> dict[str, Any]:
    """
    Source de statistiques du Hub pour le collecteur de supervision (Membre 3).

    Renvoie une enveloppe ``{"source": "hub", "genere_le", "elements"}`` conforme
    à ``valider_enveloppe()`` (pas de ``statut`` ni ``collecte_le``).

    - ``region`` absente -> niveau **national** ; fournie -> **cette région seule**.
    - ``du`` / ``au`` (ISO ``YYYY-MM-DD``) filtrent l'ingestion et les anomalies.
    """
    client_sub = str(claims.get("sub") or "inconnu")

    region_val = _valider_region(region)
    du_val = _parse_date_iso(du, "du")
    au_val = _parse_date_iso(au, "au")
    if du_val is not None and au_val is not None and du_val > au_val:
        raise HTTPException(status_code=422, detail=_DETAIL_PARAM_INVALIDE)

    try:
        with get_read_connection() as conn:
            donnees = _recuperer_indicateurs(conn, region_val, du_val, au_val)
        enveloppe = _adapter_enveloppe(donnees, du_val, au_val)
    except HTTPException:
        raise
    except Exception as exc:  # erreur DB/imprévue : 500 générique, aucune fuite
        logger.error(
            "Erreur lors de la lecture des indicateurs du Hub (%s).", type(exc).__name__
        )
        raise HTTPException(status_code=500, detail=_DETAIL_ERREUR) from exc
    finally:
        journaliser_appel(client_sub, _ROUTE, source=region_val)

    return enveloppe
