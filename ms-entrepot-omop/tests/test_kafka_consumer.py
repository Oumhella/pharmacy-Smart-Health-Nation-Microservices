"""
Tests unitaires du worker Kafka ``app.kafka_consumer`` (étape 6, sous-étapes 3 et 4).

Aucune dépendance réelle : ni Kafka (module ``confluent_kafka`` factice injecté dans
``sys.modules`` — Consumer ET Producer), ni PostgreSQL (fabrique de connexion
espionnée), ni pipeline métier (``traiter_bundle`` monkey-patché). Sont couverts :

  - la configuration du consommateur (offsets explicites) et du producteur DLQ ;
  - la souscription au topic d'ingestion ;
  - succès métier -> commit direct, sans DLQ ;
  - rejet métier / JSON invalide / tombstone / taille excessive -> DLQ puis commit ;
  - erreur PostgreSQL temporaire -> retry (nouvelle connexion à chaque tentative) ;
  - backoff exponentiel entre tentatives (1 s avant la 2e, 2 s avant la 3e) sans attente réelle ;
  - succès après retry -> commit, sans DLQ ;
  - épuisement des retries d'une erreur temporaire -> DLQ puis commit ;
  - publication DLQ confirmée -> commit de l'offset d'origine ;
  - publication DLQ échouée / expirée -> AUCUN commit, arrêt propre du worker ;
  - échec du commit après publication DLQ -> comportement « au moins une fois » ;
  - respect de ``KAFKA_DLQ_FLUSH_S`` et de ``KAFKA_MAX_MESSAGE_BYTES`` ;
  - absence de fuite (INS, pseudonyme, contenu FHIR) dans la DLQ et les logs.
"""

from __future__ import annotations

import json
import logging
import sys
import types
from contextlib import contextmanager

import psycopg
import pytest

from app import kafka_consumer
from app.services.traiter_bundle import (
    STATUT_ACCEPTE,
    STATUT_REJETE,
    STATUT_SANS_REGION,
    ErreurTraitement,
    ResultatTraitement,
)

# INS (clé Kafka) et jeton de contenu FHIR : ne doivent JAMAIS apparaître en log.
INS = "INS-0000000001"
JETON_SENSIBLE = "VALEUR-CLINIQUE-CONFIDENTIELLE-XYZ"
PSEUDONYME_SENSIBLE = "P-xxxxxxxx"


# ---------------------------------------------------------------------------
# Doublures : message, consommateur, producteur, connexion
# ---------------------------------------------------------------------------

class _FauxPartition:
    """Partition de retour d'un ``commit`` factice (porte ``error``)."""

    def __init__(self, error):
        self.error = error


class _FauxMessage:
    """Message ``confluent-kafka`` minimal (la clé porte l'INS mais n'est pas lue)."""

    def __init__(self, value, key=None, topic="g4.dossier.research-consented",
                 partition=0, offset=0, timestamp=None):
        self._value = value
        self._key = key
        self._topic = topic
        self._partition = partition
        self._offset = offset
        self._timestamp = timestamp

    def value(self):
        return self._value

    def key(self):
        return self._key

    def topic(self):
        return self._topic

    def partition(self):
        return self._partition

    def offset(self):
        return self._offset

    def error(self):
        return None

    def timestamp(self):
        return self._timestamp if self._timestamp is not None else (0, -1)


def _fabrique_connexion(compteur: list):
    """Fabrique espionnée de ``get_ingest_connection`` (une entrée par tentative)."""

    @contextmanager
    def _ouvrir():
        compteur.append(1)
        yield object()

    return _ouvrir


def _resultat(statut: str) -> ResultatTraitement:
    """Résultat de ``traiter_bundle`` factice (pas de donnée patient utile)."""
    return ResultatTraitement(
        statut=statut, code_http=200, journal_id=1, pseudonyme=PSEUDONYME_SENSIBLE,
        regions=("region_fes",), inseres={}, supprimes={}, ecartees={}, nb_anomalies=0,
    )


def _lever_transitoire(*args, **kwargs):
    """Erreur DÉFINITIVE enveloppant une erreur PostgreSQL TEMPORAIRE (connexion)."""
    raise ErreurTraitement("échec temporaire") from psycopg.OperationalError("connexion perdue")


def _lever_deadlock(*args, **kwargs):
    """Erreur TEMPORAIRE via SQLSTATE 40P01 (deadlock détecté)."""
    raise psycopg.errors.DeadlockDetected("deadlock detected")


def _lever_definitive(*args, **kwargs):
    """Erreur technique NON transitoire (aucune erreur PostgreSQL dans la chaîne)."""
    raise ValueError("bug de programmation")


def _installer_faux_kafka(monkeypatch, messages, *, livraison_ok=True,
                          flush_restant=0, produce_leve=None, commit_erreur=False):
    """
    Injecte un module ``confluent_kafka`` factice dans ``sys.modules``.

    ``Consumer.poll`` renvoie les messages fournis puis lève ``KeyboardInterrupt``
    (fin de boucle). ``Producer`` simule la livraison (callback) et le flush. Retourne
    un état partagé exposant les instances créées et les réglages de livraison.
    """
    etat: dict = {
        "messages": list(messages),
        "consommateur": None,
        "producteur": None,
        "livraison_ok": livraison_ok,
        "flush_restant": flush_restant,
        "produce_leve": produce_leve,
        "commit_erreur": commit_erreur,
    }

    class _FauxConsumer:
        def __init__(self, config):
            self.config = config
            self.abonnements: list = []
            self.commits: list = []
            self.ferme = False
            etat["consommateur"] = self

        def subscribe(self, topics):
            self.abonnements.append(topics)

        def poll(self, timeout):
            if etat["messages"]:
                return etat["messages"].pop(0)
            raise KeyboardInterrupt

        def commit(self, message=None, asynchronous=True):
            self.commits.append(message)
            if etat["commit_erreur"]:
                return [_FauxPartition(RuntimeError("commit refusé"))]
            return [_FauxPartition(None)]

        def close(self):
            self.ferme = True

    class _FauxProducer:
        def __init__(self, config):
            self.config = config
            self.produits: list = []
            self.flush_timeouts: list = []
            etat["producteur"] = self

        def produce(self, topic, key=None, value=None, callback=None):
            if etat["produce_leve"] is not None:
                raise etat["produce_leve"]
            self.produits.append({"topic": topic, "key": key, "value": value})
            if callback is not None:
                err = None if etat["livraison_ok"] else "delivery timeout"
                callback(err, None)

        def flush(self, timeout=None):
            self.flush_timeouts.append(timeout)
            return etat["flush_restant"]

    module = types.ModuleType("confluent_kafka")
    module.Consumer = _FauxConsumer
    module.Producer = _FauxProducer
    module.KafkaException = RuntimeError
    monkeypatch.setitem(sys.modules, "confluent_kafka", module)
    return etat


def _dlq_publiee(etat) -> dict:
    """Dernier message DLQ publié, sérialisé puis désérialisé (métadonnées)."""
    produits = etat["producteur"].produits
    assert produits, "aucun message DLQ publié"
    return json.loads(produits[-1]["value"].decode("utf-8"))


def _preparer(monkeypatch, messages, *, retry_max=3, **kafka):
    """Branche les doublures communes (connexion + kafka + sleep) et retourne l'état."""
    compteur_connexions: list = []
    monkeypatch.setattr(kafka_consumer, "get_ingest_connection",
                        _fabrique_connexion(compteur_connexions))
    monkeypatch.setenv("KAFKA_RETRY_MAX", str(retry_max))
    delais: list = []  # délais de backoff espionnés (time.sleep n'attend pas réellement)
    monkeypatch.setattr(kafka_consumer.time, "sleep", lambda d: delais.append(d))
    etat = _installer_faux_kafka(monkeypatch, messages, **kafka)
    etat["connexions"] = compteur_connexions
    etat["delais"] = delais
    return etat


# ---------------------------------------------------------------------------
# 1. Configuration du consommateur et du producteur
# ---------------------------------------------------------------------------

def test_configuration_consommateur_offsets_et_tailles(monkeypatch):
    monkeypatch.setenv("KAFKA_BOOTSTRAP_SERVERS", "broker:1234")
    monkeypatch.setenv("KAFKA_GROUP_ID", "grp-test")
    monkeypatch.setenv("KAFKA_AUTO_OFFSET_RESET", "latest")
    monkeypatch.setenv("KAFKA_MAX_MESSAGE_BYTES", "2048")

    cfg = kafka_consumer.construire_configuration()

    assert cfg["bootstrap.servers"] == "broker:1234"
    assert cfg["group.id"] == "grp-test"
    assert cfg["enable.auto.commit"] is False
    assert cfg["enable.auto.offset.store"] is False
    assert cfg["auto.offset.reset"] == "latest"
    assert cfg["max.partition.fetch.bytes"] == 2048
    assert cfg["fetch.max.bytes"] == 2048


def test_configuration_consommateur_defauts(monkeypatch):
    for variable in ("KAFKA_BOOTSTRAP_SERVERS", "KAFKA_GROUP_ID",
                     "KAFKA_AUTO_OFFSET_RESET", "KAFKA_MAX_MESSAGE_BYTES"):
        monkeypatch.delenv(variable, raising=False)

    cfg = kafka_consumer.construire_configuration()

    assert cfg["bootstrap.servers"] == "kafka:9092"
    assert cfg["group.id"] == "ms-entrepot-omop-ingest"
    assert cfg["auto.offset.reset"] == "earliest"
    assert cfg["max.partition.fetch.bytes"] == 1048576


def test_configuration_producteur_dlq(monkeypatch):
    monkeypatch.setenv("KAFKA_BOOTSTRAP_SERVERS", "broker:1234")
    monkeypatch.setenv("KAFKA_MAX_MESSAGE_BYTES", "4096")

    cfg = kafka_consumer.construire_configuration_dlq()

    assert cfg["bootstrap.servers"] == "broker:1234"
    assert cfg["message.max.bytes"] == 4096


def test_configuration_producteur_dlq_acceptee_par_librdkafka(monkeypatch):
    """La configuration du producteur DLQ doit être acceptée par librdkafka.

    ``confluent_kafka.Producer`` valide les clés à la construction, SANS établir de
    connexion : une propriété inconnue lève ``KafkaException``. Ce test confronte donc
    ``construire_configuration_dlq()`` au VRAI module (garde-fou contre les propriétés
    invalides type ``max.request.size``). Ignoré si ``confluent_kafka`` est absent
    (hôte sans la lib) ; exécuté dans l'image Docker où elle est installée.
    """
    pytest.importorskip("confluent_kafka")
    from confluent_kafka import Producer

    monkeypatch.setenv("KAFKA_BOOTSTRAP_SERVERS", "broker:1234")
    monkeypatch.setenv("KAFKA_MAX_MESSAGE_BYTES", "4096")

    cfg = kafka_consumer.construire_configuration_dlq()
    producteur = Producer(cfg)  # ne doit PAS lever (configuration librdkafka valide)

    assert producteur is not None


def test_souscription_au_bon_topic(monkeypatch):
    etat = _preparer(monkeypatch, [])  # aucun message -> arrêt immédiat

    code = kafka_consumer.main()

    assert code == 0
    assert etat["consommateur"].abonnements == [["g4.dossier.research-consented"]]
    assert etat["consommateur"].ferme is True


# ---------------------------------------------------------------------------
# 2. Succès métier : commit direct, AUCUNE DLQ
# ---------------------------------------------------------------------------

def test_succes_commit_sans_dlq(monkeypatch):
    appels: list = []

    def faux_traiter(payload, conn, source, **kwargs):
        appels.append((payload, source))
        return _resultat(STATUT_ACCEPTE)

    message = _FauxMessage(json.dumps({"resourceType": "Bundle"}).encode(),
                           key=INS.encode())
    monkeypatch.setattr(kafka_consumer, "traiter_bundle", faux_traiter)
    etat = _preparer(monkeypatch, [message])

    code = kafka_consumer.main()

    assert code == 0
    assert appels == [({"resourceType": "Bundle"}, "kafka")]
    assert etat["producteur"].produits == []       # aucune publication DLQ
    assert etat["consommateur"].commits == [message]


def test_sans_region_est_un_succes(monkeypatch):
    message = _FauxMessage(b"{}")
    monkeypatch.setattr(kafka_consumer, "traiter_bundle",
                        lambda *a, **k: _resultat(STATUT_SANS_REGION))
    etat = _preparer(monkeypatch, [message])

    code = kafka_consumer.main()

    assert code == 0
    assert etat["producteur"].produits == []
    assert etat["consommateur"].commits == [message]


# ---------------------------------------------------------------------------
# 3. Erreur DÉFINITIVE : rejet métier / JSON invalide / tombstone -> DLQ + commit
# ---------------------------------------------------------------------------

def test_rejet_metier_publication_dlq(monkeypatch):
    message = _FauxMessage(b"{}", offset=42, partition=1)
    monkeypatch.setattr(kafka_consumer, "traiter_bundle",
                        lambda *a, **k: _resultat(STATUT_REJETE))
    etat = _preparer(monkeypatch, [message])

    code = kafka_consumer.main()

    assert code == 0
    meta = _dlq_publiee(etat)
    assert meta["categorie"] == kafka_consumer.CATEGORIE_REJET_METIER
    assert meta["statut"] == STATUT_REJETE
    assert meta["topic_source"] == "g4.dossier.research-consented"
    assert meta["partition"] == 1
    assert meta["offset"] == 42
    assert meta["tentatives"] == 1
    assert etat["consommateur"].commits == [message]  # DLQ confirmée PUIS commit


def test_json_invalide_publication_dlq(monkeypatch):
    message = _FauxMessage(b"{ceci n'est pas du JSON", offset=7)
    # Aucun besoin de mocker traiter_bundle : la désérialisation échoue avant.
    etat = _preparer(monkeypatch, [message])

    code = kafka_consumer.main()

    assert code == 0
    meta = _dlq_publiee(etat)
    assert meta["categorie"] == kafka_consumer.CATEGORIE_ILLISIBLE
    assert meta["classe_exception"] == "JSONDecodeError"
    assert meta["offset"] == 7
    assert etat["consommateur"].commits == [message]


def test_tombstone_publication_dlq(monkeypatch):
    message = _FauxMessage(None, offset=9)  # tombstone Kafka (value=None)
    etat = _preparer(monkeypatch, [message])

    code = kafka_consumer.main()

    assert code == 0
    meta = _dlq_publiee(etat)
    assert meta["categorie"] == kafka_consumer.CATEGORIE_TOMBSTONE
    assert meta["statut"] == "tombstone"
    assert meta["offset"] == 9
    assert etat["consommateur"].commits == [message]


# ---------------------------------------------------------------------------
# 4. Erreur PostgreSQL TEMPORAIRE -> retry (nouvelle connexion à chaque tentative)
# ---------------------------------------------------------------------------

def test_erreur_temporaire_declenche_retry(monkeypatch):
    appels: list = []

    def faux_traiter(payload, conn, source, **kwargs):
        appels.append(1)
        _lever_transitoire()

    message = _FauxMessage(b"{}")
    monkeypatch.setattr(kafka_consumer, "traiter_bundle", faux_traiter)
    etat = _preparer(monkeypatch, [message], retry_max=3)

    kafka_consumer.main()

    assert len(appels) == 3                  # KAFKA_RETRY_MAX tentatives
    assert len(etat["connexions"]) == 3       # une connexion NEUVE par tentative
    assert etat["delais"] == [1, 2]           # backoff exponentiel entre tentatives
    # Retries épuisés -> DLQ (catégorie dédiée), PUIS commit.
    meta = _dlq_publiee(etat)
    assert meta["categorie"] == kafka_consumer.CATEGORIE_TEMPORAIRE_EPUISEE
    assert meta["classe_exception"] == "OperationalError"
    assert meta["tentatives"] == 3
    assert etat["consommateur"].commits == [message]


def test_deadlock_est_temporaire_et_retente(monkeypatch):
    appels: list = []

    def faux_traiter(payload, conn, source, **kwargs):
        appels.append(1)
        _lever_deadlock()

    message = _FauxMessage(b"{}")
    monkeypatch.setattr(kafka_consumer, "traiter_bundle", faux_traiter)
    etat = _preparer(monkeypatch, [message], retry_max=2)

    kafka_consumer.main()

    assert len(appels) == 2
    meta = _dlq_publiee(etat)
    assert meta["categorie"] == kafka_consumer.CATEGORIE_TEMPORAIRE_EPUISEE
    assert meta["classe_exception"] == "DeadlockDetected"


def test_backoff_exponentiel_avec_retry_max_trois(monkeypatch):
    """
    ``KAFKA_RETRY_MAX=3`` → 3 tentatives au maximum. Aucune attente avant la 1re ;
    1 s avant la 2e ; 2 s avant la 3e. La 3e étant la dernière, aucune attente
    supplémentaire : délais attendus ``[1, 2]``. Aucune attente réelle
    (``time.sleep`` espionné).
    """
    monkeypatch.setattr(kafka_consumer, "traiter_bundle", _lever_transitoire)
    message = _FauxMessage(b"{}")
    etat = _preparer(monkeypatch, [message], retry_max=3)

    kafka_consumer.main()

    assert etat["delais"] == [1, 2]       # 1re tentative immédiate, puis 1 s et 2 s
    assert len(etat["connexions"]) == 3   # une connexion NEUVE par tentative


def test_aucun_backoff_avec_une_seule_tentative(monkeypatch):
    """``KAFKA_RETRY_MAX=1`` : une seule tentative, donc AUCUN backoff."""
    monkeypatch.setattr(kafka_consumer, "traiter_bundle", _lever_transitoire)
    message = _FauxMessage(b"{}")
    etat = _preparer(monkeypatch, [message], retry_max=1)

    kafka_consumer.main()

    assert etat["delais"] == []
    assert len(etat["connexions"]) == 1
    assert _dlq_publiee(etat)["tentatives"] == 1


def test_backoff_uniquement_sur_erreur_temporaire(monkeypatch):
    """Une erreur DÉFINITIVE ne déclenche ni nouvelle tentative ni attente."""
    monkeypatch.setattr(kafka_consumer, "traiter_bundle", _lever_definitive)
    message = _FauxMessage(b"{}")
    etat = _preparer(monkeypatch, [message], retry_max=3)

    kafka_consumer.main()

    assert etat["delais"] == []
    assert len(etat["connexions"]) == 1


# ---------------------------------------------------------------------------
# 5. Succès après retry -> commit, SANS DLQ
# ---------------------------------------------------------------------------

def test_succes_apres_retry_sans_dlq(monkeypatch):
    appels: list = []

    def faux_traiter(payload, conn, source, **kwargs):
        appels.append(1)
        if len(appels) == 1:
            _lever_transitoire()   # 1re tentative : erreur temporaire
        return _resultat(STATUT_ACCEPTE)

    message = _FauxMessage(b"{}")
    monkeypatch.setattr(kafka_consumer, "traiter_bundle", faux_traiter)
    etat = _preparer(monkeypatch, [message], retry_max=3)

    code = kafka_consumer.main()

    assert code == 0
    assert len(appels) == 2                       # 1 échec + 1 succès
    assert etat["producteur"].produits == []      # aucune DLQ
    assert etat["consommateur"].commits == [message]


# ---------------------------------------------------------------------------
# 6. Épuisement des retries -> DLQ puis commit
# ---------------------------------------------------------------------------

def test_epuisement_des_retries_publication_dlq(monkeypatch):
    message = _FauxMessage(b"{}", offset=15)
    monkeypatch.setattr(kafka_consumer, "traiter_bundle", _lever_transitoire)
    etat = _preparer(monkeypatch, [message], retry_max=4)

    code = kafka_consumer.main()

    assert code == 0
    meta = _dlq_publiee(etat)
    assert meta["categorie"] == kafka_consumer.CATEGORIE_TEMPORAIRE_EPUISEE
    assert meta["tentatives"] == 4
    assert len(etat["connexions"]) == 4
    assert etat["consommateur"].commits == [message]


# ---------------------------------------------------------------------------
# 7. Publication DLQ confirmée -> commit de l'offset d'origine
# ---------------------------------------------------------------------------

def test_publication_dlq_confirmee_puis_commit(monkeypatch):
    message = _FauxMessage(b"{}")
    monkeypatch.setattr(kafka_consumer, "traiter_bundle",
                        lambda *a, **k: _resultat(STATUT_REJETE))
    etat = _preparer(monkeypatch, [message], livraison_ok=True, flush_restant=0)

    code = kafka_consumer.main()

    assert code == 0
    assert len(etat["producteur"].produits) == 1
    assert etat["consommateur"].commits == [message]


# ---------------------------------------------------------------------------
# 8. Publication DLQ échouée / expirée -> AUCUN commit, arrêt du worker
# ---------------------------------------------------------------------------

def test_publication_dlq_echouee_aucun_commit(monkeypatch):
    message = _FauxMessage(b"{}")
    monkeypatch.setattr(kafka_consumer, "traiter_bundle",
                        lambda *a, **k: _resultat(STATUT_REJETE))
    etat = _preparer(monkeypatch, [message], livraison_ok=False)

    code = kafka_consumer.main()

    assert code == 1
    assert etat["consommateur"].commits == []   # AUCUN commit
    assert etat["consommateur"].ferme is True   # arrêt propre


def test_publication_dlq_delai_depasse_aucun_commit(monkeypatch):
    message = _FauxMessage(b"{}")
    monkeypatch.setattr(kafka_consumer, "traiter_bundle",
                        lambda *a, **k: _resultat(STATUT_REJETE))
    etat = _preparer(monkeypatch, [message], livraison_ok=True, flush_restant=1)

    code = kafka_consumer.main()

    assert code == 1
    assert etat["consommateur"].commits == []


# ---------------------------------------------------------------------------
# 9. Échec du commit APRÈS publication DLQ -> comportement « au moins une fois »
# ---------------------------------------------------------------------------

def test_echec_commit_apres_dlq_comportement_documente(monkeypatch):
    """
    La DLQ est publiée avec succès mais le commit de l'offset échoue : l'offset
    n'est PAS validé, le worker s'arrête (arrêt propre, code 1) et le message sera
    re-consommé -> un DOUBLON DLQ est possible (livraison « au moins une fois »).
    """
    message = _FauxMessage(b"{}")
    monkeypatch.setattr(kafka_consumer, "traiter_bundle",
                        lambda *a, **k: _resultat(STATUT_REJETE))
    etat = _preparer(monkeypatch, [message], livraison_ok=True, commit_erreur=True)

    code = kafka_consumer.main()

    assert code == 1
    assert len(etat["producteur"].produits) == 1  # DLQ publiée une fois
    assert etat["consommateur"].commits == [message]  # commit TENTÉ mais refusé


# ---------------------------------------------------------------------------
# 10. Absence d'INS, de pseudonyme et de contenu FHIR (DLQ + logs)
# ---------------------------------------------------------------------------

def test_aucune_fuite_dans_dlq_ni_dans_les_logs(monkeypatch, caplog):
    payload = {
        "resourceType": "Bundle",
        "note": JETON_SENSIBLE,
        "entry": [{"resource": {"identifier": [{"value": INS}]}}],
    }
    message = _FauxMessage(json.dumps(payload).encode(), key=INS.encode())
    monkeypatch.setattr(kafka_consumer, "traiter_bundle",
                        lambda *a, **k: _resultat(STATUT_REJETE))
    etat = _preparer(monkeypatch, [message])

    with caplog.at_level(logging.DEBUG):
        kafka_consumer.main()

    brut_dlq = etat["producteur"].produits[-1]["value"].decode("utf-8")
    for secret in (INS, JETON_SENSIBLE, PSEUDONYME_SENSIBLE):
        assert secret not in brut_dlq
        assert secret not in caplog.text

    # La DLQ ne porte QUE les métadonnées techniques autorisées (clé None).
    meta = _dlq_publiee(etat)
    assert set(meta) == {
        "topic_source", "partition", "offset", "timestamp",
        "categorie", "statut", "classe_exception", "tentatives",
    }
    assert etat["producteur"].produits[-1]["key"] is None


# ---------------------------------------------------------------------------
# 11. Respect de KAFKA_DLQ_FLUSH_S
# ---------------------------------------------------------------------------

def test_respect_de_kafka_dlq_flush_s(monkeypatch):
    monkeypatch.setenv("KAFKA_DLQ_FLUSH_S", "2.5")
    message = _FauxMessage(b"{}")
    monkeypatch.setattr(kafka_consumer, "traiter_bundle",
                        lambda *a, **k: _resultat(STATUT_REJETE))
    etat = _preparer(monkeypatch, [message])

    kafka_consumer.main()

    assert etat["producteur"].flush_timeouts == [2.5]


# ---------------------------------------------------------------------------
# 12. Respect de KAFKA_MAX_MESSAGE_BYTES
# ---------------------------------------------------------------------------

def test_message_trop_grand_envoye_en_dlq_sans_traitement(monkeypatch):
    appels: list = []
    monkeypatch.setattr(kafka_consumer, "traiter_bundle",
                        lambda *a, **k: appels.append(1) or _resultat(STATUT_ACCEPTE))
    monkeypatch.setenv("KAFKA_MAX_MESSAGE_BYTES", "16")
    message = _FauxMessage(b"x" * 64, offset=3)  # 64 octets > limite de 16
    etat = _preparer(monkeypatch, [message])

    code = kafka_consumer.main()

    assert code == 0
    assert appels == []                           # le métier n'est PAS appelé
    meta = _dlq_publiee(etat)
    assert meta["categorie"] == kafka_consumer.CATEGORIE_TAILLE
    assert etat["consommateur"].commits == [message]


def test_message_dans_la_limite_est_traite(monkeypatch):
    monkeypatch.setattr(kafka_consumer, "traiter_bundle",
                        lambda *a, **k: _resultat(STATUT_ACCEPTE))
    monkeypatch.setenv("KAFKA_MAX_MESSAGE_BYTES", "1024")
    message = _FauxMessage(b"{}")
    etat = _preparer(monkeypatch, [message])

    kafka_consumer.main()

    assert etat["producteur"].produits == []
    assert etat["consommateur"].commits == [message]
