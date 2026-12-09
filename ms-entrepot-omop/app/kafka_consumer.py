"""
Consommateur Kafka d'ingestion (étape 6, sous-étapes 3 et 4) — worker INDÉPENDANT de FastAPI.

Ce module reçoit les Bundles FHIR R4 publiés par le DPI sur le topic
``get_kafka_topic_ingest()`` et délègue le traitement au pipeline MÉTIER CENTRAL
``app.services.traiter_bundle.traiter_bundle`` (``source="kafka"``), EXACTEMENT comme
la route HTTP ``POST /ingest/fhir`` (``source="http"``). Aucune logique de conversion
ni d'ingestion n'est dupliquée : ce worker n'est qu'une couche de transport.

Exécution : ``python -m app.kafka_consumer`` (worker autonome, sans FastAPI).

Sécurité (règles STRICTES) :
  - la CLÉ Kafka est l'INS : elle n'est NI lue NI journalisée NI stockée ;
  - le CONTENU FHIR du message n'est jamais journalisé ;
  - aucun pseudonyme ni donnée personnelle n'apparaît dans les logs NI dans la DLQ ;
  - la DLQ ne porte QUE des métadonnées techniques non sensibles (topic source,
    partition, offset, timestamp, catégorie d'erreur, statut/code de rejet, classe
    de l'exception, nombre de tentatives) ; ni l'INS, ni le Bundle, ni un pseudonyme,
    ni le message d'origine n'y figurent, même sous forme de champ facultatif ;
  - les messages DLQ sont produits avec une clé Kafka ``None``.

Gestion des offsets (livraison « au moins une fois ») :
  - ``enable.auto.commit=false`` et ``enable.auto.offset.store=false`` : la
    validation d'un offset est EXPLICITE ;
  - succès métier (``accepte`` / ``sans_region``) : commit direct ;
  - erreur DÉFINITIVE (rejet métier, JSON invalide, tombstone, validation définitive,
    exception non transitoire) : publication en DLQ PUIS commit de l'offset d'origine ;
  - erreur TEMPORAIRE (connexion PostgreSQL, deadlock, sérialisation, …) : retry avec
    une NOUVELLE connexion PostgreSQL à chaque tentative, borné par ``KAFKA_RETRY_MAX``
    et séparé par un backoff exponentiel (1 s, 2 s, 4 s, …) ;
  - retries épuisés (erreur temporaire) : publication en DLQ PUIS commit ;
  - l'offset d'origine n'est JAMAIS validé AVANT confirmation effective de la livraison
    DLQ (callback de livraison ``confluent-kafka`` + ``flush`` borné par
    ``KAFKA_DLQ_FLUSH_S``) ;
  - si la publication DLQ échoue ou expire : AUCUN commit, arrêt propre du worker (le
    message sera re-consommé ultérieurement).

Limites de taille : ``KAFKA_MAX_MESSAGE_BYTES`` borne à la fois le message CONSOMMÉ
(vérifié en Python, avant toute désérialisation) et le message PRODUIT vers la DLQ
(``message.max.bytes`` du producteur librdkafka, propriété valide côté client).
L'alignement avec ``message.max.bytes`` du broker est assuré en sous-étape 5 via
l'infrastructure Docker Compose.
"""

from __future__ import annotations

import json
import logging
import time
from dataclasses import dataclass

import psycopg

from app.config import (
    get_kafka_auto_offset_reset,
    get_kafka_bootstrap_servers,
    get_kafka_dlq_flush_s,
    get_kafka_group_id,
    get_kafka_max_message_bytes,
    get_kafka_retry_max,
    get_kafka_topic_dlq,
    get_kafka_topic_ingest,
)
from app.database import get_ingest_connection
from app.services.traiter_bundle import (
    STATUT_ACCEPTE,
    STATUT_SANS_REGION,
    ErreurJournal,
    ErreurTraitement,
    traiter_bundle,
)

logger = logging.getLogger(__name__)

# Source transmise au pipeline métier (contrainte CHECK réelle : 'kafka' | 'http').
SOURCE = "kafka"

# Issues internes d'un traitement de message (avant décision DLQ / retry).
ISSUE_TRAITE = "traite"          # succès métier -> commit
ISSUE_DLQ = "dlq"                # erreur définitive -> DLQ puis commit
ISSUE_TEMPORAIRE = "temporaire"  # erreur temporaire -> retry

# Décision de la boucle principale après traitement d'un message.
RESULTAT_POURSUIVRE = "poursuivre"
RESULTAT_ARRET = "arret"

# Catégories DLQ (métadonnées techniques uniquement, aucune donnée patient).
CATEGORIE_TOMBSTONE = "tombstone"
CATEGORIE_ILLISIBLE = "message_illisible"
CATEGORIE_TAILLE = "taille_excessive"
CATEGORIE_REJET_METIER = "rejet_metier"
CATEGORIE_DEFINITIVE = "erreur_definitive"
CATEGORIE_TEMPORAIRE = "erreur_temporaire"
CATEGORIE_TEMPORAIRE_EPUISEE = "erreur_temporaire_epuisee"

# Seuls ces statuts du pipeline autorisent la validation directe de l'offset.
_STATUTS_SUCCES = frozenset({STATUT_ACCEPTE, STATUT_SANS_REGION})

# Classes SQLSTATE PostgreSQL considérées comme TRANSITOIRES :
#   08 connection_exception        (connexion impossible / interrompue),
#   40 transaction_rollback        (deadlock 40P01, serialization_failure 40001),
#   53 insufficient_resources      (mémoire/disque/…),
#   57 operator_intervention       (arrêt administrateur / redémarrage).
# Toute autre erreur PostgreSQL est considérée comme DÉFINITIVE.
_CLASSES_SQLSTATE_TRANSITOIRES = frozenset({"08", "40", "53", "57"})

# Sentinelle « aucune confirmation de livraison » (distincte de ``None`` = succès).
_NON_LIVRE = object()


@dataclass
class ResultatMessage:
    """
    Résultat d'un traitement de message (jamais de donnée patient).

    ``issue``           : ``ISSUE_TRAITE`` | ``ISSUE_DLQ`` | ``ISSUE_TEMPORAIRE``.
    ``categorie``       : catégorie DLQ (erreur définitive ou temporaire).
    ``statut``          : statut/code de rejet si disponible (jamais une donnée patient).
    ``classe_exception``: nom de la classe d'exception technique si disponible.
    """

    issue: str
    categorie: str | None = None
    statut: str | None = None
    classe_exception: str | None = None


# ---------------------------------------------------------------------------
# Configuration
# ---------------------------------------------------------------------------

def construire_configuration() -> dict:
    """
    Construit la configuration du CONSommateur ``confluent-kafka``.

    La validation d'offset est EXPLICITE (``enable.auto.commit=false`` et
    ``enable.auto.offset.store=false``), le positionnement initial suit la
    configuration existante, et les limites de récupération par partition et par
    requête sont alignées sur ``KAFKA_MAX_MESSAGE_BYTES`` (cohérence de taille).
    """
    taille_max = get_kafka_max_message_bytes()
    return {
        "bootstrap.servers": get_kafka_bootstrap_servers(),
        "group.id": get_kafka_group_id(),
        "enable.auto.commit": False,
        "enable.auto.offset.store": False,
        "auto.offset.reset": get_kafka_auto_offset_reset(),
        "max.partition.fetch.bytes": taille_max,
        "fetch.max.bytes": taille_max,
    }


def construire_configuration_dlq() -> dict:
    """
    Construit la configuration du PRODUCTEUR DLQ.

    ``message.max.bytes`` borne la taille maximale acceptée par le producteur librdkafka,
    alignée sur ``KAFKA_MAX_MESSAGE_BYTES`` : cohérent avec la limite du message consommé.
    """
    return {
        "bootstrap.servers": get_kafka_bootstrap_servers(),
        "message.max.bytes": get_kafka_max_message_bytes(),
    }


# ---------------------------------------------------------------------------
# Traitement métier d'UN message (aucun commit, aucune publication)
# ---------------------------------------------------------------------------

def traiter_message(message, conn) -> ResultatMessage:
    """
    Désérialise puis traite UN message ; ne valide AUCUN offset et ne publie rien.

    ``message`` : objet message ``confluent-kafka`` (``value()``, ``topic()``,
    ``partition()``, ``offset()``, ``timestamp()``). La clé (INS) et le contenu FHIR
    ne sont jamais lus/journalisés.
    ``conn``    : connexion ``autocommit=True`` (``get_ingest_connection``).

    Classe l'issue en ``ISSUE_TRAITE`` (succès), ``ISSUE_DLQ`` (erreur définitive à
    envoyer en DLQ) ou ``ISSUE_TEMPORAIRE`` (erreur transitoire à réessayer).
    """
    valeur = message.value()

    if valeur is None:
        # Tombstone Kafka : aucun traitement possible -> erreur DÉFINITIVE.
        logger.warning(
            "Tombstone (partition=%s offset=%s) : envoi en DLQ.",
            message.partition(), message.offset(),
        )
        return ResultatMessage(ISSUE_DLQ, CATEGORIE_TOMBSTONE, statut="tombstone")

    taille = _taille_octets(valeur)
    if taille > get_kafka_max_message_bytes():
        logger.warning(
            "Message hors taille (partition=%s offset=%s, %s octets) : envoi en DLQ.",
            message.partition(), message.offset(), taille,
        )
        return ResultatMessage(ISSUE_DLQ, CATEGORIE_TAILLE)

    try:
        payload = json.loads(valeur)
    except (TypeError, ValueError) as exc:
        # value=None (tombstone, traité plus haut) ou JSON invalide -> DÉFINITIVE.
        logger.warning(
            "Message illisible (partition=%s offset=%s) : envoi en DLQ.",
            message.partition(), message.offset(),
        )
        return ResultatMessage(ISSUE_DLQ, CATEGORIE_ILLISIBLE,
                               classe_exception=type(exc).__name__)

    try:
        resultat = traiter_bundle(payload, conn, source=SOURCE)
    except (ErreurTraitement, ErreurJournal, ValueError) as exc:
        return _classer_exception(exc, message)
    except Exception as exc:  # erreur imprévue : on vérifie sa nature avant de trancher
        return _classer_exception(exc, message)

    if resultat.statut in _STATUTS_SUCCES:
        return ResultatMessage(ISSUE_TRAITE)

    # ``rejete`` : échec métier -> erreur DÉFINITIVE (DLQ, sans retry).
    logger.warning(
        "Message rejeté (partition=%s offset=%s statut=%s) : envoi en DLQ.",
        message.partition(), message.offset(), resultat.statut,
    )
    return ResultatMessage(ISSUE_DLQ, CATEGORIE_REJET_METIER, statut=resultat.statut)


def _classer_exception(exc: BaseException, message) -> ResultatMessage:
    """Classe une exception en erreur TEMPORAIRE (retry) ou DÉFINITIVE (DLQ)."""
    classe = _classe_profonde(exc)
    if _est_transitoire(exc):
        logger.warning(
            "Erreur temporaire (partition=%s offset=%s, %s) : nouvelle tentative.",
            message.partition(), message.offset(), classe,
        )
        return ResultatMessage(ISSUE_TEMPORAIRE, CATEGORIE_TEMPORAIRE,
                               classe_exception=classe)
    logger.error(
        "Erreur définitive (partition=%s offset=%s, %s) : envoi en DLQ.",
        message.partition(), message.offset(), classe,
    )
    return ResultatMessage(ISSUE_DLQ, CATEGORIE_DEFINITIVE, classe_exception=classe)


# ---------------------------------------------------------------------------
# Nature des exceptions (temporaire vs définitif)
# ---------------------------------------------------------------------------

def _chaine_exceptions(exc: BaseException):
    """Parcourt une exception et ses causes (``__cause__`` / ``__context__``)."""
    vus: set = set()
    courant: BaseException | None = exc
    while courant is not None and id(courant) not in vus:
        vus.add(id(courant))
        yield courant
        courant = courant.__cause__ or courant.__context__


def _est_transitoire(exc: BaseException) -> bool:
    """Vrai si une erreur PostgreSQL TRANSITOIRE figure dans la chaîne d'exception."""
    return any(
        isinstance(e, psycopg.Error) and _psycopg_transitoire(e)
        for e in _chaine_exceptions(exc)
    )


def _psycopg_transitoire(exc: psycopg.Error) -> bool:
    """Erreur PostgreSQL transitoire (connexion, deadlock, sérialisation, ressources)."""
    if isinstance(exc, (psycopg.OperationalError, psycopg.InterfaceError)):
        return True
    sqlstate = getattr(exc, "sqlstate", None)
    return bool(sqlstate) and sqlstate[:2] in _CLASSES_SQLSTATE_TRANSITOIRES


def _classe_profonde(exc: BaseException) -> str:
    """Nom de la classe la plus spécifique (erreur PostgreSQL sous-jacente si présente)."""
    for e in _chaine_exceptions(exc):
        if isinstance(e, psycopg.Error):
            return type(e).__name__
    cause = exc.__cause__
    if isinstance(cause, BaseException):
        return type(cause).__name__
    return type(exc).__name__


# ---------------------------------------------------------------------------
# Contenu et publication DLQ
# ---------------------------------------------------------------------------

def construire_metadonnees_dlq(message, *, categorie, statut=None,
                               classe_exception=None, tentatives=1) -> dict:
    """
    Métadonnées techniques DLQ — AUCUNE donnée patient, AUCUN contenu FHIR.

    Ne JAMAIS inclure : clé Kafka (INS), contenu FHIR, Bundle d'origine, pseudonyme,
    identifiant patient ni aucune donnée de liaison. Aucun champ ne porte le message
    d'origine, même en option.
    """
    return {
        "topic_source": message.topic(),
        "partition": message.partition(),
        "offset": message.offset(),
        "timestamp": _timestamp(message),
        "categorie": categorie,
        "statut": statut,
        "classe_exception": classe_exception,
        "tentatives": tentatives,
    }


def publier_dlq(producer, metadonnees: dict) -> bool:
    """
    Publie un message DLQ (métadonnées seules, clé ``None``) et n'accepte la réussite
    qu'APRÈS confirmation effective de livraison par Kafka.

    Confirmation = callback de livraison ``confluent-kafka`` sans erreur ET ``flush``
    borné par ``KAFKA_DLQ_FLUSH_S`` sans message restant. Toute exception de
    production/flush, tout dépassement de délai ou toute erreur de livraison renvoie
    ``False`` (l'appelant NE DOIT PAS valider l'offset d'origine).
    """
    try:
        payload = json.dumps(metadonnees, ensure_ascii=True).encode("utf-8")
    except (TypeError, ValueError):
        return False

    issue: dict = {"erreur": _NON_LIVRE}

    def _confirmation(err, _msg):
        issue["erreur"] = err

    try:
        producer.produce(
            get_kafka_topic_dlq(), key=None, value=payload, callback=_confirmation,
        )
    except Exception:  # file pleine, message trop grand, broker injoignable, …
        return False

    try:
        restant = producer.flush(get_kafka_dlq_flush_s())
    except Exception:
        return False

    if restant:
        return False  # délai ``KAFKA_DLQ_FLUSH_S`` dépassé : livraison non confirmée
    return issue["erreur"] is None


def _taille_octets(valeur) -> int:
    """Taille en octets d'une valeur de message (``bytes`` ou ``str``)."""
    if isinstance(valeur, (bytes, bytearray)):
        return len(valeur)
    if isinstance(valeur, str):
        return len(valeur.encode("utf-8"))
    return 0


def _timestamp(message):
    """Timestamp du message (ms) s'il est disponible, sinon ``None``."""
    getter = getattr(message, "timestamp", None)
    if getter is None:
        return None
    try:
        _type, ms = getter()
    except Exception:
        return None
    if ms is None or ms < 0:
        return None
    return ms


# ---------------------------------------------------------------------------
# Orchestration : retry + DLQ + commit
# ---------------------------------------------------------------------------

def _traiter_sur_nouvelle_connexion(message) -> ResultatMessage:
    """Ouvre une connexion d'ingestion NEUVE et traite le message."""
    try:
        with get_ingest_connection() as conn:
            return traiter_message(message, conn)
    except psycopg.Error as exc:
        # Échec d'ouverture de la connexion PostgreSQL : erreur TEMPORAIRE.
        return ResultatMessage(ISSUE_TEMPORAIRE, CATEGORIE_TEMPORAIRE,
                               classe_exception=type(exc).__name__)


def _valider_offset(consumer, message) -> None:
    """Valide (commit synchrone) l'offset du message ; échoue si non confirmé."""
    partitions = consumer.commit(message=message, asynchronous=False)
    if any(partition.error is not None for partition in partitions):
        raise RuntimeError("Échec de la confirmation de l'offset Kafka.")


def _valider(consumer, message) -> str:
    """Valide l'offset ; renvoie ``RESULTAT_ARRET`` en cas d'échec de validation."""
    try:
        _valider_offset(consumer, message)
    except Exception as exc:
        logger.error(
            "Échec de la validation d'offset (partition=%s offset=%s, %s) : "
            "arrêt du worker (livraison « au moins une fois »).",
            message.partition(), message.offset(), type(exc).__name__,
        )
        return RESULTAT_ARRET
    return RESULTAT_POURSUIVRE


def _attendre_avant_retry(tentative: int) -> None:
    """
    Backoff exponentiel entre deux tentatives d'une erreur PostgreSQL temporaire.

    ``tentative`` est le numéro de la tentative À VENIR (≥ 2) : 1 s avant la 2e,
    2 s avant la 3e, 4 s avant la 4e, etc. Aucune attente avant la 1re tentative.
    """
    delai = 2 ** (tentative - 2)
    logger.info("Nouvelle tentative %s dans %s s.", tentative, delai)
    time.sleep(delai)


def consommer_message(consumer, producer, message) -> str:
    """
    Traite un message, avec retry des erreurs TEMPORAIRES, puis décide.

      - succès métier               -> commit de l'offset ;
      - erreur DÉFINITIVE           -> publication DLQ confirmée PUIS commit ;
      - erreur TEMPORAIRE           -> retry (nouvelle connexion PostgreSQL) ;
      - retries épuisés             -> publication DLQ confirmée PUIS commit ;
      - publication DLQ échouée     -> AUCUN commit, arrêt propre du worker.

    ``KAFKA_RETRY_MAX`` borne le NOMBRE TOTAL de tentatives d'une erreur temporaire ;
    un backoff exponentiel (1 s, 2 s, 4 s, …) sépare les tentatives successives.
    Retourne ``RESULTAT_POURSUIVRE`` ou ``RESULTAT_ARRET``.

    Livraison « au moins une fois » : si la publication DLQ réussit mais que le commit
    échoue ensuite, l'offset n'est pas validé et le message sera re-consommé — un
    DOUBLON DLQ est alors possible (accepté, cf. ``_valider``).
    """
    max_tentatives = max(get_kafka_retry_max(), 1)
    resultat = ResultatMessage(ISSUE_TEMPORAIRE)
    tentative = 0

    while tentative < max_tentatives:
        tentative += 1
        if tentative > 1:
            _attendre_avant_retry(tentative)  # backoff exponentiel (erreur temporaire)
        resultat = _traiter_sur_nouvelle_connexion(message)
        if resultat.issue == ISSUE_TRAITE:
            return _valider(consumer, message)
        if resultat.issue != ISSUE_TEMPORAIRE:
            break  # erreur définitive : aucune tentative supplémentaire

    categorie = (CATEGORIE_TEMPORAIRE_EPUISEE
                 if resultat.issue == ISSUE_TEMPORAIRE else resultat.categorie)
    metadonnees = construire_metadonnees_dlq(
        message, categorie=categorie, statut=resultat.statut,
        classe_exception=resultat.classe_exception, tentatives=tentative,
    )
    if not publier_dlq(producer, metadonnees):
        logger.error(
            "Publication DLQ non confirmée (partition=%s offset=%s) : "
            "offset non validé, arrêt du worker.",
            message.partition(), message.offset(),
        )
        return RESULTAT_ARRET
    return _valider(consumer, message)


# ---------------------------------------------------------------------------
# Boucle principale
# ---------------------------------------------------------------------------

def executer(consumer, producer) -> int:
    """
    Boucle principale : souscrit au topic d'ingestion, consomme, traite, décide.

    Retourne 1 si le worker doit s'arrêter sans valider l'offset (échec de publication
    DLQ ou échec de commit) ; sinon boucle jusqu'à ``KeyboardInterrupt``.
    """
    consumer.subscribe([get_kafka_topic_ingest()])
    logger.info(
        "Écoute du topic %s (groupe %s).", get_kafka_topic_ingest(), get_kafka_group_id()
    )
    while True:
        message = consumer.poll(1.0)
        if message is None:
            continue
        if message.error():
            logger.warning(
                "Erreur Kafka (partition=%s offset=%s).",
                message.partition(), message.offset(),
            )
            continue
        if consommer_message(consumer, producer, message) == RESULTAT_ARRET:
            return 1


def main() -> int:
    """Point d'entrée du worker (``python -m app.kafka_consumer``)."""
    from confluent_kafka import Consumer, Producer

    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")
    consumer = Consumer(construire_configuration())
    producer = Producer(construire_configuration_dlq())
    try:
        return executer(consumer, producer)
    except KeyboardInterrupt:
        return 0
    finally:
        consumer.close()


if __name__ == "__main__":
    raise SystemExit(main())
