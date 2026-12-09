"""Traduction code source -> concept_id OMOP via le schéma ``vocab`` (étape 3).

``concept_id(code, systeme, relation=None)`` :

1. normalise le ``system`` FHIR en ``vocabulary_id`` Athena ;
2. cherche le concept d'origine par ``(vocabulary_id, concept_code)`` en
   ignorant les concepts invalidés (``invalid_reason IS NULL``) ;
3. suit la relation demandée (``"Maps to"`` par défaut) vers le concept
   standard : s'il y a plusieurs cibles, la plus petite ``concept_id`` est
   retenue (choix déterministe) — **sauf pour l'ATC** (voir ``_resoudre``) ;
4. si le concept d'origine est lui-même standard (``standard_concept = 'S'``)
   et n'a pas de ``Maps to``, son propre ``concept_id`` est retourné ;
5. sinon (``vocab`` vide, code ou système inconnu, base indisponible), repli sur
   ``app/services/mapping_codes.py`` (utilisé tel quel, jamais modifié), sinon 0.

Le code d'origine n'est jamais perdu ni modifié : c'est à l'appelant de le
conserver dans les colonnes ``*_source_value``.

La relation suivie est un **réglage** : pour l'ATC, qui se relie à RxNorm par une
relation spécifique, la passer via ``relation=...`` (par ex. ``"ATC - RxNorm"``).
Elle n'est pas supposée ici : la valeur doit être constatée sur les fichiers
Athena (voir scripts/charger_vocab.py).

Cache mémoire par ``(système normalisé, code, relation)``, vidable via
``vider_cache()``. Aucun journal ne contient de donnée patient.
"""

from __future__ import annotations

import psycopg

from app.database import get_read_connection
from app.services import mapping_codes

# --- Systèmes FHIR -> vocabulary_id Athena --------------------------------
_SYSTEMES: dict[str, str] = {
    "http://loinc.org": "LOINC",
    "http://snomed.info/sct": "SNOMED",
    "http://hl7.org/fhir/sid/icd-10": "ICD10",
    "http://www.whocc.no/atc": "ATC",
    "http://www.nlm.nih.gov/research/umls/rxnorm": "RxNorm",
}

# Relation suivie par défaut.
RELATION_MAPS_TO = "Maps to"

# Repli par vocabulary_id (dictionnaires figés de mapping_codes.py).
_REPLIS = {
    "LOINC": mapping_codes.concept_loinc,
    "SNOMED": mapping_codes.concept_snomed_condition,
    "RxNorm": mapping_codes.concept_rxnorm,
}

_CACHE: dict[tuple[str | None, str, str], int] = {}


def normaliser_systeme(systeme: str | None) -> str | None:
    """Normalise un ``system`` FHIR et le traduit en ``vocabulary_id``.

    Insensible à la casse, aux espaces (internes et de bord) et à la barre
    oblique finale. Retourne None si le système est inconnu.
    """
    if not systeme:
        return None
    normalise = "".join(systeme.split()).lower().rstrip("/")
    return _SYSTEMES.get(normalise)


def vider_cache() -> None:
    """Vide le cache mémoire (utile entre tests / après un rechargement)."""
    _CACHE.clear()


def _repli(vocabulary_id: str | None, code: str) -> int:
    fonction = _REPLIS.get(vocabulary_id)
    return fonction(code) if fonction is not None else 0


def _resoudre(vocabulary_id: str | None, code: str, relation: str) -> int:
    if vocabulary_id is None:
        return _repli(None, code)
    try:
        with get_read_connection() as conn:
            origine = conn.execute(
                "SELECT concept_id, standard_concept FROM vocab.concept "
                "WHERE vocabulary_id = %s AND concept_code = %s "
                "AND invalid_reason IS NULL "
                "ORDER BY concept_id LIMIT 1",
                (vocabulary_id, code),
            ).fetchone()
            if origine is None:
                return _repli(vocabulary_id, code)
            concept_id_origine, standard = origine
            cibles = conn.execute(
                "SELECT DISTINCT concept_id_2 FROM vocab.concept_relationship "
                "WHERE concept_id_1 = %s AND relationship_id = %s "
                "AND invalid_reason IS NULL "
                "ORDER BY concept_id_2",
                (concept_id_origine, relation),
            ).fetchall()
    except (psycopg.Error, RuntimeError):
        # Base indisponible ou schéma vocab absent : repli silencieux.
        return _repli(vocabulary_id, code)

    if vocabulary_id == "ATC":
        # ATC : les relations 'Maps to' éclatent certains codes en plusieurs
        # ingrédients (476 codes ATC sont des associations médicamenteuses) ;
        # n'en garder qu'un seul serait un résultat faux. On ne traduit donc
        # que le cas mono-cible, et on renvoie 0 (aucune ou plusieurs cibles).
        return cibles[0][0] if len(cibles) == 1 else 0
    if cibles:
        return cibles[0][0]
    if standard == "S":
        return concept_id_origine
    return _repli(vocabulary_id, code)


def concept_id(code, systeme: str | None, relation: str | None = None) -> int:
    """Retourne le ``concept_id`` OMOP standard pour un code source.

    ``systeme`` : ``system`` FHIR. ``relation`` : relation à suivre (défaut
    ``"Maps to"``). Retourne 0 si le code reste introuvable.
    """
    if code is None:
        return 0
    code = str(code)
    vocabulary_id = normaliser_systeme(systeme)
    relation = relation or RELATION_MAPS_TO
    cle = (vocabulary_id, code, relation)
    resultat = _CACHE.get(cle)
    if resultat is None:
        resultat = _resoudre(vocabulary_id, code, relation)
        _CACHE[cle] = resultat
    return resultat


def choisir_coding(codings, systemes_preferes):
    """Choisit un ``coding`` FHIR selon l'ordre des systèmes préférés.

    Parcourt ``systemes_preferes`` dans l'ordre et retourne le premier coding
    dont le système normalisé correspond. Ne prend jamais ``coding[0]`` à
    l'aveugle. Retourne None si aucun système préféré ne correspond.
    """
    if not codings:
        return None
    preferences = [normaliser_systeme(s) for s in systemes_preferes]
    for pref in preferences:
        if pref is None:
            continue
        for coding in codings:
            if normaliser_systeme(coding.get("system")) == pref \
                    and coding.get("code") is not None:
                return coding
    return None
