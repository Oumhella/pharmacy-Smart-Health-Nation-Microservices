"""
Pipeline complet d'ingestion d'un Bundle DPI (étape 5B) + JOURNAL D'INGESTION.

``traiter_bundle`` enchaîne les briques déjà écrites (lecture tolérante, routage
par ressource, conversion en lignes OMOP, écriture idempotente) et tient le
journal ``admin.journal_ingestion`` / ``admin.anomalies``.

C'est une FONCTION APPELABLE : elle ne dépend NI de la route HTTP NI du
consommateur Kafka (connexion, ``concept_fn`` et horloge sont injectés). Ce module
n'est branché nulle part.

Sécurité :
  - l'INS n'est ni journalisé ni présent dans un message : il ne sert QU'À
    ``pseudonymiser`` ;
  - ``erreur`` ne contient QUE le nom de la classe d'exception (jamais ``str(e)``) ;
  - ``id_ressource_fhir`` / ``etablissement_id`` ne sont écrits que s'ils ont la
    forme d'un identifiant (sinon ``'invalide'``) : aucun texte libre.

Atomicité : ``traiter_bundle`` EXIGE une connexion ``autocommit=True`` (voir
``conn``). Dans ce mode, l'écriture des données et celle du journal sont DEUX
transactions serveur DISTINCTES ; le journal est écrit APRÈS et dans TOUS les cas
(y compris après un rollback des données), afin qu'un rejeu soit possible. Une
connexion en ``autocommit=False`` est refusée (``ValueError``) avant toute
écriture.

Mapping HTTP (étape 5C — la route branche ``traiter_bundle``) :
  - ``accepte`` / ``sans_region`` -> ``code_http`` 200 ;
  - ``rejete`` -> ``code_http`` 400 (illisible) ou 422 (inutilisable) ;
  - ``ErreurTraitement`` -> HTTP 500 (données NON écrites ; ligne de journal
    ``erreur`` DÉJÀ présente) ;
  - ``ErreurJournal``    -> HTTP 500 (données éventuellement écrites ; journal
    absent ou en échec) ;
  - ``ValueError`` (source inconnue, connexion non autocommit) -> HTTP 500
    (erreur de programmation).
"""

from __future__ import annotations

import re
from dataclasses import dataclass
from datetime import datetime, timezone

import psycopg
from psycopg import sql
from psycopg.types.json import Jsonb

from app.services import vocab
from app.services.conversion_dpi import convertir
from app.services.ecriture_omop import ErreurEcriture, ecrire_conversion
from app.services.lecture_bundle import BundleIllisible, BundleInutilisable, lire_bundle
from app.services.pseudonymisation import pseudonymiser
from app.services.routage_ressources import router_ressources

# Sources autorisées (contrainte CHECK réelle : source IN ('kafka','http')).
SOURCES = ("kafka", "http")

# Statuts du journal (la colonne n'a PAS de CHECK : « accepte », « sans_region »,
# « rejete » et « erreur » sont tous acceptés par le schéma réel).
STATUT_ACCEPTE = "accepte"
STATUT_SANS_REGION = "sans_region"
STATUT_REJETE = "rejete"
STATUT_ERREUR = "erreur"

# Pseudonyme de remplacement quand aucun patient n'a pu être identifié.
PSEUDONYME_INCONNU = "inconnu"

# Messages GÉNÉRIQUES (jamais de valeur de donnée patient).
_MESSAGE_ERREUR = "Échec de l'ingestion : les données n'ont pas été écrites."
_MESSAGE_JOURNAL = "Échec de l'écriture du journal d'ingestion."

# Un identifiant FHIR/établissement exploitable (aucun espace, aucun texte libre).
_RE_IDENTIFIANT = re.compile(r"^[A-Za-z0-9._:/-]{1,100}$")


class ErreurTraitement(Exception):
    """Échec de l'écriture des données (le journal a déjà été écrit)."""


class ErreurJournal(Exception):
    """Échec de l'écriture du journal (après une écriture de données réussie)."""


@dataclass
class ResultatTraitement:
    """
    Résultat d'un traitement de Bundle (jamais de donnée patient).

    ``inseres`` / ``supprimes`` : ``region -> table -> nb`` (vides si aucune
    écriture n'a eu lieu). ``ecartees`` : ressources jetées par type + nombre
    d'entrées invalides. ``repr()`` ne peut pas contenir l'INS (jamais conservé).
    """

    statut: str
    code_http: int
    journal_id: int | None
    pseudonyme: str
    regions: tuple[str, ...]
    inseres: dict[str, dict[str, int]]
    supprimes: dict[str, dict[str, int]]
    ecartees: dict
    nb_anomalies: int


def _horloge_utc() -> datetime:
    return datetime.now(timezone.utc)


def traiter_bundle(payload, conn, source, concept_fn=None, horloge=None) -> ResultatTraitement:
    """
    Traite un Bundle DPI : lecture -> routage -> conversion -> écriture -> journal.

    ``payload``    : Bundle FHIR (dict déjà désérialisé).
    ``conn``       : connexion psycopg3 fournie par l'appelant (autocommit ou non).
    ``source``     : ``"kafka"`` ou ``"http"`` (sinon ``ValueError`` AVANT écriture).
    ``concept_fn`` : ``(code, systeme) -> int`` injectable (défaut ``vocab.concept_id``).
    ``horloge``    : callable -> ``datetime`` (défaut : maintenant UTC).

    Lève ``ErreurTraitement`` si l'écriture des données échoue (journal déjà
    écrit) et ``ErreurJournal`` si le journal échoue après une écriture réussie.
    """
    if source not in SOURCES:
        raise ValueError("Source inconnue : attendu 'kafka' ou 'http'.")
    if not conn.autocommit:
        raise ValueError("traiter_bundle exige une connexion autocommit=True.")
    if concept_fn is None:
        concept_fn = vocab.concept_id
    if horloge is None:
        horloge = _horloge_utc

    t0 = horloge()

    # 1. Lecture tolérante (aucune donnée écrite en cas de rejet).
    try:
        bundle_lu = lire_bundle(payload)
    except BundleIllisible as exc:
        return _rejeter(conn, source, t0, horloge, code_http=400, erreur=type(exc).__name__)
    except BundleInutilisable as exc:
        return _rejeter(conn, source, t0, horloge, code_http=422, erreur=type(exc).__name__)

    # 2. Pseudonyme : l'INS ne sert QU'À cela (même fonction que ``convertir``).
    pseudonyme = pseudonymiser(bundle_lu.ins)

    # 3. Routage puis conversion (fonctions pures). Un bug ici est journalisé
    #    comme une erreur (régions vides : aucune écriture n'a eu lieu).
    try:
        routage = router_ressources(bundle_lu)
        resultat = convertir(bundle_lu, routage, concept_fn=concept_fn)
    except Exception as exc:
        try:
            _ecrire_journal(
                conn, source=source, pseudonyme=pseudonyme, regions=(),
                lignes_par_table={}, ressources_ecartees={}, statut=STATUT_ERREUR,
                t0=t0, horloge=horloge, erreur=type(exc).__name__, anomalies=(),
            )
        except Exception as exc_journal:
            raise ErreurJournal(_MESSAGE_JOURNAL) from exc_journal
        raise ErreurTraitement(_MESSAGE_ERREUR) from exc

    ecartees = {"entrees_invalides": bundle_lu.entrees_invalides}
    ecartees.update(bundle_lu.ecartees)
    anomalies = resultat.anomalies

    # 4. Aucune région : ni écriture ni suppression (trou de référentiel).
    if routage.aucune_region or not resultat.regions:
        journal_id = _ecrire_journal(
            conn, source=source, pseudonyme=pseudonyme, regions=(),
            lignes_par_table={}, ressources_ecartees=ecartees, statut=STATUT_SANS_REGION,
            t0=t0, horloge=horloge, erreur=None, anomalies=anomalies,
        )
        return ResultatTraitement(
            STATUT_SANS_REGION, 200, journal_id, pseudonyme, (),
            {}, {}, ecartees, len(anomalies),
        )

    # 5. Écriture des données dans SA transaction.
    try:
        ecriture = ecrire_conversion(conn, resultat, pseudonyme)
    except (ErreurEcriture, psycopg.Error) as exc:
        # Journal « erreur » dans une transaction SÉPARÉE et POSTÉRIEURE, puis
        # l'erreur est relevée à l'appelant (Kafka pourra réessayer / DLQ).
        try:
            _ecrire_journal(
                conn, source=source, pseudonyme=pseudonyme, regions=resultat.regions,
                lignes_par_table={}, ressources_ecartees={}, statut=STATUT_ERREUR,
                t0=t0, horloge=horloge, erreur=_nom_exception(exc), anomalies=anomalies,
            )
        except Exception as exc_journal:  # écriture ET journal en échec : on chaîne
            raise ErreurJournal(_MESSAGE_JOURNAL) from exc_journal
        raise ErreurTraitement(_MESSAGE_ERREUR) from exc

    # 6. Journal de succès (transaction séparée et postérieure).
    try:
        journal_id = _ecrire_journal(
            conn, source=source, pseudonyme=pseudonyme, regions=resultat.regions,
            lignes_par_table=ecriture.inseres, ressources_ecartees=ecartees,
            statut=STATUT_ACCEPTE, t0=t0, horloge=horloge, erreur=None, anomalies=anomalies,
        )
    except Exception as exc_journal:
        raise ErreurJournal(_MESSAGE_JOURNAL) from exc_journal

    return ResultatTraitement(
        STATUT_ACCEPTE, 200, journal_id, pseudonyme, resultat.regions,
        ecriture.inseres, ecriture.supprimes, ecartees, len(anomalies),
    )


# --- Rejet (aucune donnée écrite) ----------------------------------------------

def _rejeter(conn, source, t0, horloge, *, code_http, erreur) -> ResultatTraitement:
    """Journalise un rejet (pseudonyme de remplacement) sans aucune donnée OMOP."""
    journal_id = _ecrire_journal(
        conn, source=source, pseudonyme=PSEUDONYME_INCONNU, regions=(),
        lignes_par_table={}, ressources_ecartees={}, statut=STATUT_REJETE,
        t0=t0, horloge=horloge, erreur=erreur, anomalies=(),
    )
    return ResultatTraitement(
        STATUT_REJETE, code_http, journal_id, PSEUDONYME_INCONNU, (),
        {}, {}, {}, 0,
    )


# --- Journal (transaction séparée) ---------------------------------------------

def _ecrire_journal(conn, *, source, pseudonyme, regions, lignes_par_table,
                    ressources_ecartees, statut, t0, horloge, erreur,
                    anomalies) -> int:
    """
    Écrit 1 ligne de journal + 1 ligne d'anomalie par anomalie (même transaction).

    Le journal est TOUJOURS dans une transaction propre, postérieure à l'écriture
    des données : il existe donc même si les données ont fait un rollback.
    """
    duree_ms = int((horloge() - t0).total_seconds() * 1000)
    with conn.transaction():
        ligne = conn.execute(
            sql.SQL(
                "INSERT INTO admin.journal_ingestion "
                "(recu_le, source, pseudonyme, regions, lignes_par_table, "
                " ressources_ecartees, statut, duree_ms, erreur) "
                "VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s) RETURNING id"
            ),
            (
                t0, source, pseudonyme, list(regions),
                Jsonb(lignes_par_table), Jsonb(ressources_ecartees),
                statut, duree_ms, erreur,
            ),
        ).fetchone()
        journal_id = ligne[0]
        for anomalie in anomalies:
            conn.execute(
                sql.SQL(
                    "INSERT INTO admin.anomalies "
                    "(journal_id, type_ressource, id_ressource_fhir, "
                    " etablissement_id, motif) VALUES (%s, %s, %s, %s, %s)"
                ),
                (
                    journal_id,
                    anomalie.type_ressource,
                    _valeur_identifiant(anomalie.id_fhir),
                    _valeur_identifiant(anomalie.etablissement_id),
                    anomalie.motif,
                ),
            )
    return journal_id


def _nom_exception(exc: BaseException) -> str:
    """Nom de la classe d'exception (sous-jacente si l'erreur est enveloppée)."""
    cause = exc.__cause__
    if isinstance(cause, BaseException):
        return type(cause).__name__
    return type(exc).__name__


def _valeur_identifiant(valeur) -> str:
    """Identifiant journalisable, sinon ``'invalide'`` (aucun texte libre)."""
    if isinstance(valeur, str) and _RE_IDENTIFIANT.match(valeur):
        return valeur
    return "invalide"
